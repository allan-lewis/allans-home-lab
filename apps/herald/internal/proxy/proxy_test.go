package proxy

import (
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"net/url"
	"testing"
)

func quietLogger() *slog.Logger { return slog.New(slog.NewTextHandler(io.Discard, nil)) }

func TestForwardsToUpstreamMetrics(t *testing.T) {
	var gotPath, gotQuery, gotHost string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotPath, gotQuery, gotHost = r.URL.Path, r.URL.RawQuery, r.Host
		_, _ = io.WriteString(w, "node_load1 0.5\n")
	}))
	defer upstream.Close()

	target, _ := url.Parse(upstream.URL)
	h := New(target, quietLogger())

	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "http://herald:9102/whatever?name[]=x", nil))

	if rec.Code != http.StatusOK || rec.Body.String() != "node_load1 0.5\n" {
		t.Fatalf("response = %d %q", rec.Code, rec.Body)
	}
	if gotPath != "/metrics" || gotQuery != "name[]=x" || gotHost != target.Host {
		t.Fatalf("upstream saw path=%q query=%q host=%q", gotPath, gotQuery, gotHost)
	}
}

func TestUpstreamDownIsBadGateway(t *testing.T) {
	upstream := httptest.NewServer(http.NotFoundHandler())
	target, _ := url.Parse(upstream.URL)
	upstream.Close() // nothing listens there now

	rec := httptest.NewRecorder()
	New(target, quietLogger()).ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/metrics", nil))
	if rec.Code != http.StatusBadGateway {
		t.Fatalf("status = %d, want 502", rec.Code)
	}
}
