// Package server builds herald's HTTP routes.
package server

import (
	"net/http"
)

// healthBody is herald's liveness response. It only says the process is
// serving; collection problems show up in the metrics instead.
const healthBody = `{"status":"ok"}`

// Mode decides which path the metrics handler is mounted on.
type Mode int

const (
	// Direct serves herald's own metrics on /metrics; other paths are 404.
	Direct Mode = iota
	// Proxy forwards every path except /healthz, matching the original
	// homelab-metrics behaviour.
	Proxy
)

// NewHandler returns herald's routes: GET /healthz and the metrics handler.
func NewHandler(mode Mode, metrics http.Handler) http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(healthBody))
	})
	if mode == Proxy {
		mux.Handle("/", metrics)
	} else {
		mux.Handle("/metrics", metrics)
	}
	return mux
}
