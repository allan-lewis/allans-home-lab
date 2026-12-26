// Package config reads herald's settings from environment variables.
//
// The variable names predate the rename from homelab-metrics and are kept
// as-is, so existing NixOS and Ansible deployments keep working unchanged.
package config

import (
	"fmt"
	"net/url"
	"strconv"
	"strings"
	"time"
)

const (
	// DefaultPort is the port Prometheus scrapes on every host.
	DefaultPort = 9102

	// DefaultPublicIPURL returns the caller's public address as plain text.
	DefaultPublicIPURL = "https://icanhazip.com"

	// DefaultPublicIPInterval is how often the public address is refreshed.
	// The HomelabPublicIPMetricStale alert fires after 20 minutes without a
	// successful refresh, so this must stay well below that.
	DefaultPublicIPInterval = 2 * time.Minute
)

// Config is herald's runtime configuration.
type Config struct {
	// Port is the TCP port to listen on (env PORT).
	Port int

	// ForwardURL, when set, switches herald into proxy mode: every request
	// except /healthz is forwarded to this URL's /metrics endpoint, and
	// herald collects nothing itself (env FORWARD_METRICS_URL).
	ForwardURL *url.URL

	// NixOSMetrics enables the NixOS generation collector (env
	// ENABLE_NIXOS_METRICS). Only meaningful on NixOS hosts, with the Nix
	// profile directory and /run mounted into the container.
	NixOSMetrics bool

	// PublicIPURL is the service queried for the public IPv4 address (env
	// PUBLIC_IP_URL). Overridable mainly for local testing.
	PublicIPURL string

	// PublicIPInterval is how often the public address is refreshed.
	PublicIPInterval time.Duration
}

// Proxying reports whether herald runs in proxy mode.
func (c Config) Proxying() bool {
	return c.ForwardURL != nil
}

// Load builds a Config from getenv (normally os.Getenv). Unset or empty
// variables take their defaults; malformed values are errors rather than
// being silently replaced, so a typo in a deployment fails at startup.
func Load(getenv func(string) string) (Config, error) {
	cfg := Config{
		Port:             DefaultPort,
		PublicIPURL:      DefaultPublicIPURL,
		PublicIPInterval: DefaultPublicIPInterval,
	}

	if raw := strings.TrimSpace(getenv("PORT")); raw != "" {
		port, err := strconv.Atoi(raw)
		if err != nil || port < 1 || port > 65535 {
			return Config{}, fmt.Errorf("PORT must be a number from 1 to 65535, got %q", raw)
		}
		cfg.Port = port
	}

	if raw := strings.TrimSpace(getenv("FORWARD_METRICS_URL")); raw != "" {
		u, err := parseHTTPURL(raw)
		if err != nil {
			return Config{}, fmt.Errorf("FORWARD_METRICS_URL: %w", err)
		}
		cfg.ForwardURL = u
	}

	enabled, err := parseBool(getenv("ENABLE_NIXOS_METRICS"))
	if err != nil {
		return Config{}, fmt.Errorf("ENABLE_NIXOS_METRICS: %w", err)
	}
	cfg.NixOSMetrics = enabled

	if raw := strings.TrimSpace(getenv("PUBLIC_IP_URL")); raw != "" {
		if _, err := parseHTTPURL(raw); err != nil {
			return Config{}, fmt.Errorf("PUBLIC_IP_URL: %w", err)
		}
		cfg.PublicIPURL = raw
	}

	if cfg.Proxying() && cfg.NixOSMetrics {
		return Config{}, fmt.Errorf("ENABLE_NIXOS_METRICS has no effect with FORWARD_METRICS_URL set; unset one of them")
	}

	return cfg, nil
}

func parseHTTPURL(raw string) (*url.URL, error) {
	u, err := url.Parse(raw)
	if err != nil {
		return nil, fmt.Errorf("invalid URL %q: %w", raw, err)
	}
	if u.Scheme != "http" && u.Scheme != "https" {
		return nil, fmt.Errorf("URL %q must start with http:// or https://", raw)
	}
	if u.Host == "" {
		return nil, fmt.Errorf("URL %q has no host", raw)
	}
	return u, nil
}

func parseBool(raw string) (bool, error) {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "", "0", "false", "no", "off":
		return false, nil
	case "1", "true", "yes", "on":
		return true, nil
	default:
		return false, fmt.Errorf("expected true/false, yes/no, on/off or 1/0, got %q", raw)
	}
}
