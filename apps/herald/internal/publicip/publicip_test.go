package publicip

import (
	"context"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/prometheus/client_golang/prometheus"
	"github.com/prometheus/client_golang/prometheus/testutil"
)

// Documentation-range addresses (RFC 5737) stand in for real ones.
const (
	addrA = "198.51.100.7"
	addrB = "203.0.113.42"
)

func quietLogger() *slog.Logger { return slog.New(slog.NewTextHandler(io.Discard, nil)) }

func TestParseIPv4(t *testing.T) {
	for raw, want := range map[string]string{
		addrA + "\n":         addrA,
		"  " + addrB + " \n": addrB,
		"::ffff:" + addrA:    addrA,
	} {
		got, err := ParseIPv4(raw)
		if err != nil || got.String() != want {
			t.Errorf("ParseIPv4(%q) = %v, %v; want %s", raw, got, err, want)
		}
	}
	for _, raw := range []string{"", "not an ip", "2001:db8::1", "198.51.100", "<html>"} {
		if _, err := ParseIPv4(raw); err == nil {
			t.Errorf("ParseIPv4(%q) should fail", raw)
		}
	}
}

func TestNumeric(t *testing.T) {
	for raw, want := range map[string]uint32{
		"0.0.0.0":         0,
		"1.2.3.4":         16909060,
		"255.255.255.255": 4294967295,
		addrA:             3325256711,
	} {
		if got := Numeric(netip.MustParseAddr(raw)); got != want {
			t.Errorf("Numeric(%s) = %d, want %d", raw, got, want)
		}
	}
}

// ipServer serves whatever body/status is currently set, and records the
// User-Agent of the last request.
type ipServer struct {
	mu        sync.Mutex
	body      string
	status    int
	userAgent string
}

func (s *ipServer) set(status int, body string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.status, s.body = status, body
}

func (s *ipServer) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.userAgent = r.UserAgent()
	w.WriteHeader(s.status)
	_, _ = io.WriteString(w, s.body)
}

func newFetcher(t *testing.T, s *ipServer) Fetcher {
	ts := httptest.NewServer(s)
	t.Cleanup(ts.Close)
	return Fetcher{URL: ts.URL, Client: ts.Client(), UserAgent: "homelab-herald/test"}
}

func TestFetch(t *testing.T) {
	s := &ipServer{}
	f := newFetcher(t, s)

	s.set(http.StatusOK, addrA+"\n")
	got, err := f.Fetch(context.Background())
	if err != nil || got.String() != addrA {
		t.Fatalf("Fetch = %v, %v", got, err)
	}
	if s.userAgent != "homelab-herald/test" {
		t.Errorf("User-Agent = %q", s.userAgent)
	}

	for name, tc := range map[string]struct {
		status int
		body   string
	}{
		"server error": {http.StatusServiceUnavailable, addrA},
		"redirect":     {http.StatusFound, addrA},
		"ipv6":         {http.StatusOK, "2001:db8::1"},
		"html page":    {http.StatusOK, "<html><body>rate limited</body></html>"},
		"huge body":    {http.StatusOK, strings.Repeat("9", 10_000)},
	} {
		t.Run(name, func(t *testing.T) {
			s.set(tc.status, tc.body)
			if _, err := f.Fetch(context.Background()); err == nil {
				t.Fatal("expected an error")
			}
		})
	}
}

func TestFetchHonoursContext(t *testing.T) {
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		<-r.Context().Done()
	}))
	defer ts.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 50*time.Millisecond)
	defer cancel()
	f := Fetcher{URL: ts.URL, Client: ts.Client()}
	if _, err := f.Fetch(ctx); err == nil {
		t.Fatal("expected the cancelled request to fail")
	}
}

func TestReporterUpdate(t *testing.T) {
	s := &ipServer{}
	reg := prometheus.NewRegistry()
	r, err := NewReporter(reg, newFetcher(t, s), quietLogger())
	if err != nil {
		t.Fatal(err)
	}
	clock := time.Unix(1_800_000_000, 0)
	r.now = func() time.Time { return clock }

	// First address.
	s.set(http.StatusOK, addrA)
	if err := r.Update(context.Background()); err != nil {
		t.Fatal(err)
	}
	expect(t, reg, `
# HELP homelab_public_ip_last_success_unix Unix timestamp of the last successful public IP metric update
# TYPE homelab_public_ip_last_success_unix gauge
homelab_public_ip_last_success_unix 1.8e+09
# HELP homelab_public_ip_numeric Numeric representation of the public IPv4 address
# TYPE homelab_public_ip_numeric gauge
homelab_public_ip_numeric{public_ip="198.51.100.7"} 3.325256711e+09
`)

	// A failed lookup keeps the old value and timestamp.
	clock = clock.Add(2 * time.Minute)
	s.set(http.StatusBadGateway, "")
	if err := r.Update(context.Background()); err == nil {
		t.Fatal("expected the failed lookup to return an error")
	}
	expect(t, reg, `
# HELP homelab_public_ip_last_success_unix Unix timestamp of the last successful public IP metric update
# TYPE homelab_public_ip_last_success_unix gauge
homelab_public_ip_last_success_unix 1.8e+09
# HELP homelab_public_ip_numeric Numeric representation of the public IPv4 address
# TYPE homelab_public_ip_numeric gauge
homelab_public_ip_numeric{public_ip="198.51.100.7"} 3.325256711e+09
`)

	// A new address replaces the old series rather than adding a second.
	s.set(http.StatusOK, addrB)
	if err := r.Update(context.Background()); err != nil {
		t.Fatal(err)
	}
	expect(t, reg, `
# HELP homelab_public_ip_last_success_unix Unix timestamp of the last successful public IP metric update
# TYPE homelab_public_ip_last_success_unix gauge
homelab_public_ip_last_success_unix 1.80000012e+09
# HELP homelab_public_ip_numeric Numeric representation of the public IPv4 address
# TYPE homelab_public_ip_numeric gauge
homelab_public_ip_numeric{public_ip="203.0.113.42"} 3.405803818e+09
`)
}

func TestReporterRunStopsOnCancel(t *testing.T) {
	s := &ipServer{}
	s.set(http.StatusOK, addrA)
	r, err := NewReporter(prometheus.NewRegistry(), newFetcher(t, s), quietLogger())
	if err != nil {
		t.Fatal(err)
	}

	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})
	go func() { r.Run(ctx, time.Hour); close(done) }()

	// Run updates immediately, before the first tick.
	deadline := time.Now().Add(2 * time.Second)
	for testutil.CollectAndCount(r.numeric) == 0 {
		if time.Now().After(deadline) {
			t.Fatal("Run did not update immediately")
		}
		time.Sleep(10 * time.Millisecond)
	}

	cancel()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("Run did not return after cancel")
	}
}

func expect(t *testing.T, reg *prometheus.Registry, want string) {
	t.Helper()
	if err := testutil.GatherAndCompare(reg, strings.NewReader(want)); err != nil {
		t.Fatal(err)
	}
}
