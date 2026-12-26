package main

import (
	"context"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/config"
)

// The metric families herald exports in direct mode without NixOS metrics.
// The homelab_public_ip_* names are consumed by alerts and the dashboard,
// and go_*/process_* by anyone graphing the exporter itself, so losing one
// is a breaking change.
var wantFamilies = []string{
	"herald_build_info",
	"homelab_public_ip_last_success_unix",
	"homelab_public_ip_numeric",
	"go_goroutines",
	"go_memstats_alloc_bytes",
	"process_cpu_seconds_total",
	"process_resident_memory_bytes",
}

func TestNewRegistryExportsTheContractMetrics(t *testing.T) {
	ip := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		_, _ = io.WriteString(w, "198.51.100.7\n")
	}))
	defer ip.Close()

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	cfg := config.Config{PublicIPURL: ip.URL, PublicIPInterval: time.Hour}
	reg, err := newRegistry(ctx, cfg, slog.New(slog.NewTextHandler(io.Discard, nil)))
	if err != nil {
		t.Fatal(err)
	}

	// The public IP gauge only appears after the first lookup completes.
	deadline := time.Now().Add(5 * time.Second)
	for {
		families, err := reg.Gather()
		if err != nil {
			t.Fatal(err)
		}
		got := map[string]bool{}
		for _, f := range families {
			got[f.GetName()] = true
		}
		missing := ""
		for _, name := range wantFamilies {
			if !got[name] {
				missing = name
				break
			}
		}
		if missing == "" {
			if got["nixos_system_info"] || got["herald_nixos_collect_success"] {
				t.Fatal("NixOS metrics exported although ENABLE_NIXOS_METRICS is off")
			}
			return
		}
		if time.Now().After(deadline) {
			t.Fatalf("metric family %s never appeared", missing)
		}
		time.Sleep(20 * time.Millisecond)
	}
}
