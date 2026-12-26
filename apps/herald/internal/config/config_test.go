package config

import (
	"strings"
	"testing"
)

func env(vars map[string]string) func(string) string {
	return func(k string) string { return vars[k] }
}

func TestLoadDefaults(t *testing.T) {
	cfg, err := Load(env(nil))
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Port != DefaultPort || cfg.PublicIPURL != DefaultPublicIPURL ||
		cfg.PublicIPInterval != DefaultPublicIPInterval || cfg.NixOSMetrics {
		t.Fatalf("unexpected defaults: %+v", cfg)
	}
}

func TestLoadOverrides(t *testing.T) {
	cfg, err := Load(env(map[string]string{
		"PORT":                 " 9203 ",
		"ENABLE_NIXOS_METRICS": "TRUE",
		"PUBLIC_IP_URL":        "http://127.0.0.1:8080/ip",
	}))
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Port != 9203 || !cfg.NixOSMetrics || cfg.PublicIPURL != "http://127.0.0.1:8080/ip" {
		t.Fatalf("overrides not applied: %+v", cfg)
	}
}

func TestParseBool(t *testing.T) {
	for raw, want := range map[string]bool{
		"": false, "0": false, "false": false, "No": false, "off": false,
		"1": true, "true": true, "Yes": true, " on ": true,
	} {
		got, err := parseBool(raw)
		if err != nil || got != want {
			t.Errorf("parseBool(%q) = %v, %v; want %v", raw, got, err, want)
		}
	}
}

func TestLoadRejectsBadValues(t *testing.T) {
	cases := map[string]struct {
		vars    map[string]string
		mention string
	}{
		"non-numeric port":   {map[string]string{"PORT": "http"}, "PORT"},
		"port out of range":  {map[string]string{"PORT": "70000"}, "PORT"},
		"port zero":          {map[string]string{"PORT": "0"}, "PORT"},
		"removed proxy mode": {map[string]string{"FORWARD_METRICS_URL": "http://localhost:9100"}, "FORWARD_METRICS_URL"},
		"typo in bool":       {map[string]string{"ENABLE_NIXOS_METRICS": "ture"}, "ENABLE_NIXOS_METRICS"},
		"public IP URL":      {map[string]string{"PUBLIC_IP_URL": "ftp://example.com"}, "PUBLIC_IP_URL"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			_, err := Load(env(tc.vars))
			if err == nil {
				t.Fatal("expected an error")
			}
			if !strings.Contains(err.Error(), tc.mention) {
				t.Fatalf("error %q should name %s", err, tc.mention)
			}
		})
	}
}
