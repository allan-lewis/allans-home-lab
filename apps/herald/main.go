// herald runs on every homelab host and announces that host's state as
// Prometheus metrics: its public IPv4 address and, on NixOS, its system
// generations. See README.md.
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"runtime"
	"syscall"
	"time"

	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/config"
	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/nixos"
	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/proxy"
	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/publicip"
	"github.com/allan-lewis/allans-home-lab/apps/herald/internal/server"
	"github.com/prometheus/client_golang/prometheus"
	"github.com/prometheus/client_golang/prometheus/collectors"
	"github.com/prometheus/client_golang/prometheus/promhttp"
)

// version is set at build time with -ldflags "-X main.version=1.2.3".
var version = "dev"

const usage = `usage: herald [--version]

herald takes no other arguments; it is configured with environment
variables (PORT, ENABLE_NIXOS_METRICS, FORWARD_METRICS_URL, PUBLIC_IP_URL).
See README.md.
`

func main() {
	switch {
	case len(os.Args) == 2 && (os.Args[1] == "--version" || os.Args[1] == "-version"):
		fmt.Println(version)
		return
	case len(os.Args) > 1:
		fmt.Fprint(os.Stderr, usage)
		os.Exit(2)
	}

	logger := slog.New(slog.NewTextHandler(os.Stderr, nil))
	if err := run(logger); err != nil {
		logger.Error("herald stopped", "error", err)
		os.Exit(1)
	}
}

func run(logger *slog.Logger) error {
	cfg, err := config.Load(os.Getenv)
	if err != nil {
		return err
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	var handler http.Handler
	if cfg.Proxying() {
		logger.Info("proxy mode: forwarding metrics requests", "target", cfg.ForwardURL.String())
		handler = server.NewHandler(server.Proxy, proxy.New(cfg.ForwardURL, logger))
	} else {
		reg, err := newRegistry(ctx, cfg, logger)
		if err != nil {
			return err
		}
		handler = server.NewHandler(server.Direct,
			promhttp.InstrumentMetricHandler(reg, promhttp.HandlerFor(reg, promhttp.HandlerOpts{})))
	}

	srv := &http.Server{
		Addr:              fmt.Sprintf(":%d", cfg.Port),
		Handler:           handler,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      30 * time.Second,
		IdleTimeout:       2 * time.Minute,
	}

	errc := make(chan error, 1)
	go func() {
		logger.Info("herald listening", "version", version, "addr", srv.Addr)
		errc <- srv.ListenAndServe()
	}()

	select {
	case err := <-errc:
		return err
	case <-ctx.Done():
	}

	logger.Info("shutting down")
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	if err := srv.Shutdown(shutdownCtx); err != nil && !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}

// newRegistry registers everything herald exports in direct mode and
// starts the public IP refresh loop, which stops when ctx is cancelled.
func newRegistry(ctx context.Context, cfg config.Config, logger *slog.Logger) (*prometheus.Registry, error) {
	reg := prometheus.NewRegistry()

	// The Go runtime and process metrics the default registry used to
	// provide, so existing dashboards keep their data.
	reg.MustRegister(collectors.NewGoCollector(), collectors.NewProcessCollector(collectors.ProcessCollectorOpts{}))

	reg.MustRegister(prometheus.NewGaugeFunc(prometheus.GaugeOpts{
		Name:        "herald_build_info",
		Help:        "herald's version and Go version. Value is always 1.",
		ConstLabels: prometheus.Labels{"version": version, "goversion": runtime.Version()},
	}, func() float64 { return 1 }))

	reporter, err := publicip.NewReporter(reg, publicip.Fetcher{
		URL:       cfg.PublicIPURL,
		Client:    &http.Client{Timeout: 10 * time.Second},
		UserAgent: "homelab-herald/" + version,
	}, logger)
	if err != nil {
		return nil, err
	}
	go reporter.Run(ctx, cfg.PublicIPInterval)

	if cfg.NixOSMetrics {
		reg.MustRegister(nixos.NewCollector(nixos.DefaultPaths, logger))
		logger.Info("NixOS generation metrics enabled")
	}

	return reg, nil
}
