package server

import (
	"io"
	"net/http"
	"net/http/httptest"
	"testing"
)

// metricsStub stands in for the real metrics handler and records the path
// it was asked for.
func metricsStub(seen *string) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		*seen = r.URL.Path
		_, _ = io.WriteString(w, "metrics")
	})
}

func get(t *testing.T, h http.Handler, method, path string) *httptest.ResponseRecorder {
	t.Helper()
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest(method, path, nil))
	return rec
}

func TestHealthz(t *testing.T) {
	var seen string
	h := NewHandler(metricsStub(&seen))
	rec := get(t, h, http.MethodGet, "/healthz")
	if rec.Code != http.StatusOK || rec.Body.String() != healthBody ||
		rec.Header().Get("Content-Type") != "application/json" {
		t.Fatalf("/healthz = %d %q %q", rec.Code, rec.Body, rec.Header())
	}
	if seen != "" {
		t.Fatal("/healthz reached the metrics handler")
	}
}

func TestRoutes(t *testing.T) {
	var seen string
	h := NewHandler(metricsStub(&seen))

	if rec := get(t, h, http.MethodGet, "/metrics"); rec.Code != http.StatusOK || seen != "/metrics" {
		t.Fatalf("/metrics = %d, handler saw %q", rec.Code, seen)
	}
	for _, path := range []string{"/", "/metrics/extra", "/favicon.ico"} {
		if rec := get(t, h, http.MethodGet, path); rec.Code != http.StatusNotFound {
			t.Errorf("%s = %d, want 404", path, rec.Code)
		}
	}
}
