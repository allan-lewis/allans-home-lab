// Package publicip reports the host's public IPv4 address as a Prometheus
// metric.
//
// Every host runs herald, so Prometheus sees one public address per host.
// Normally they all agree, except regulus, which routes through a VPN. The
// HomelabPublicIPPatternInvalid alert relies on exactly that: it fires
// unless there are exactly two distinct addresses across the fleet, which
// catches both a dropped VPN and an unexpected route change.
package publicip

import (
	"context"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/netip"
	"strings"
	"sync"
	"time"

	"github.com/prometheus/client_golang/prometheus"
)

// maxBodyBytes bounds how much of the lookup service's response is read.
// A dotted IPv4 address plus whitespace is at most ~20 bytes.
const maxBodyBytes = 64

// Fetcher looks up the public IPv4 address from a plain-text service such
// as icanhazip.com.
type Fetcher struct {
	URL       string
	Client    *http.Client
	UserAgent string
}

// Fetch returns the public IPv4 address. An IPv6 answer is an error: the
// numeric metric encodes an IPv4 address as a uint32.
func (f Fetcher) Fetch(ctx context.Context) (netip.Addr, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, f.URL, nil)
	if err != nil {
		return netip.Addr{}, err
	}
	if f.UserAgent != "" {
		req.Header.Set("User-Agent", f.UserAgent)
	}

	resp, err := f.Client.Do(req)
	if err != nil {
		return netip.Addr{}, err
	}
	defer resp.Body.Close()

	if resp.StatusCode < 200 || resp.StatusCode > 299 {
		return netip.Addr{}, fmt.Errorf("%s returned %s", f.URL, resp.Status)
	}

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxBodyBytes+1))
	if err != nil {
		return netip.Addr{}, fmt.Errorf("reading response from %s: %w", f.URL, err)
	}
	if len(body) > maxBodyBytes {
		return netip.Addr{}, fmt.Errorf("response from %s is longer than %d bytes", f.URL, maxBodyBytes)
	}

	return ParseIPv4(string(body))
}

// ParseIPv4 parses a public IPv4 address, tolerating surrounding
// whitespace and IPv4-mapped IPv6 notation.
func ParseIPv4(raw string) (netip.Addr, error) {
	addr, err := netip.ParseAddr(strings.TrimSpace(raw))
	if err != nil {
		return netip.Addr{}, fmt.Errorf("not an IP address: %q", strings.TrimSpace(raw))
	}
	addr = addr.Unmap()
	if !addr.Is4() {
		return netip.Addr{}, errors.New("IPv6 public address is not supported")
	}
	return addr, nil
}

// Numeric returns an IPv4 address as a big-endian uint32, e.g. 1.2.3.4 is
// 16909060. Prometheus stores it exactly: float64 holds integers up to 2^53.
func Numeric(addr netip.Addr) uint32 {
	b := addr.As4()
	return uint32(b[0])<<24 | uint32(b[1])<<16 | uint32(b[2])<<8 | uint32(b[3])
}

// Reporter keeps the public IP metrics current.
type Reporter struct {
	fetcher Fetcher
	logger  *slog.Logger
	now     func() time.Time

	numeric     *prometheus.GaugeVec
	lastSuccess prometheus.Gauge

	mu      sync.Mutex
	current netip.Addr
}

// NewReporter creates a Reporter and registers its metrics on reg.
//
// The metric names and the public_ip label are a contract with the
// dashboard and the alert rules (see docs/contracts.md); don't rename them.
func NewReporter(reg prometheus.Registerer, fetcher Fetcher, logger *slog.Logger) (*Reporter, error) {
	r := &Reporter{
		fetcher: fetcher,
		logger:  logger,
		now:     time.Now,
		numeric: prometheus.NewGaugeVec(prometheus.GaugeOpts{
			Name: "homelab_public_ip_numeric",
			Help: "Numeric representation of the public IPv4 address",
		}, []string{"public_ip"}),
		lastSuccess: prometheus.NewGauge(prometheus.GaugeOpts{
			Name: "homelab_public_ip_last_success_unix",
			Help: "Unix timestamp of the last successful public IP metric update",
		}),
	}
	for _, c := range []prometheus.Collector{r.numeric, r.lastSuccess} {
		if err := reg.Register(c); err != nil {
			return nil, err
		}
	}
	return r, nil
}

// Update fetches the address once and updates the metrics. On failure the
// previous value stays in place and the last-success timestamp doesn't
// move, which is what the staleness alert watches.
func (r *Reporter) Update(ctx context.Context) error {
	addr, err := r.fetcher.Fetch(ctx)
	if err != nil {
		return err
	}

	r.mu.Lock()
	defer r.mu.Unlock()

	// The address is a label, so a new address is a new series. Drop the
	// old one, or the exporter would keep reporting the stale address.
	if r.current.IsValid() && r.current != addr {
		r.numeric.DeleteLabelValues(r.current.String())
		r.logger.Info("public IP changed", "from", r.current.String(), "to", addr.String())
	} else if !r.current.IsValid() {
		r.logger.Info("public IP found", "address", addr.String())
	}

	r.numeric.WithLabelValues(addr.String()).Set(float64(Numeric(addr)))
	r.lastSuccess.Set(float64(r.now().Unix()))
	r.current = addr
	return nil
}

// Run updates immediately, then every interval until ctx is cancelled.
// Failures are logged and retried on the next tick.
func (r *Reporter) Run(ctx context.Context, interval time.Duration) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()

	for {
		if err := r.Update(ctx); err != nil && ctx.Err() == nil {
			r.logger.Warn("public IP update failed", "error", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
		}
	}
}
