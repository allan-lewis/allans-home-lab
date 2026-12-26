// Package server builds herald's HTTP routes.
package server

import (
	"net/http"
)

// healthBody is herald's liveness response. It only says the process is
// serving; collection problems show up in the metrics instead.
const healthBody = `{"status":"ok"}`

// NewHandler returns herald's routes: GET /healthz, the metrics handler on
// /metrics, and 404 for everything else.
func NewHandler(metrics http.Handler) http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(healthBody))
	})
	mux.Handle("/metrics", metrics)
	return mux
}
