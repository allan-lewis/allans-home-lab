// Package proxy implements herald's proxy mode: it serves another
// exporter's /metrics on herald's port, so a host whose exporter can't
// listen on the standard port can still be scraped there.
package proxy

import (
	"log/slog"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"time"
)

// New returns a handler that forwards every request to target's /metrics,
// keeping the query string. Upstream failures become 502 responses.
func New(target *url.URL, logger *slog.Logger) http.Handler {
	return &httputil.ReverseProxy{
		Rewrite: func(r *httputil.ProxyRequest) {
			r.SetURL(target)
			r.Out.URL.Path = "/metrics"
			r.Out.URL.RawPath = ""
			r.Out.Host = target.Host
		},
		Transport: &http.Transport{
			Proxy:                 http.ProxyFromEnvironment,
			DialContext:           (&net.Dialer{Timeout: 5 * time.Second}).DialContext,
			ResponseHeaderTimeout: 10 * time.Second,
			MaxIdleConns:          4,
			IdleConnTimeout:       90 * time.Second,
		},
		ErrorHandler: func(w http.ResponseWriter, r *http.Request, err error) {
			logger.Warn("forwarding metrics request failed", "target", target.String(), "error", err)
			http.Error(w, "upstream metrics unavailable", http.StatusBadGateway)
		},
	}
}
