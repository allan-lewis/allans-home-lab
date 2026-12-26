package nixos

import (
	"bytes"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/prometheus/client_golang/prometheus/testutil"
)

const (
	gen22 = "/nix/store/4nfgq5mliynm02f5fs2cjrs14cfcqw8f-nixos-system-bellatrix-26.11.20261128.8ce6465"
	gen23 = "/nix/store/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa-nixos-system-bellatrix-26.11.20261201.1234567"
	gen24 = "/nix/store/lsza3f5rbjwq9il90i78b2103jmi8cin-nixos-system-bellatrix-27.05.20261226.abcdef0"
	test  = "/nix/store/tttttttttttttttttttttttttttttttt-nixos-system-bellatrix-27.05.20261227.fedcba9"
)

// host is a fake NixOS filesystem layout in a temp directory. Symlink
// targets don't need to exist: the collector only reads the links.
type host struct {
	t     *testing.T
	paths Paths
}

func newHost(t *testing.T) *host {
	root := t.TempDir()
	profiles := filepath.Join(root, "profiles")
	if err := os.Mkdir(profiles, 0o755); err != nil {
		t.Fatal(err)
	}
	return &host{t: t, paths: Paths{
		ProfilesDir:   profiles,
		SystemProfile: filepath.Join(profiles, "system"),
		CurrentSystem: filepath.Join(root, "current-system"),
		BootedSystem:  filepath.Join(root, "booted-system"),
	}}
}

func (h *host) link(path, target string, mtime time.Time) {
	h.t.Helper()
	if err := os.Symlink(target, path); err != nil {
		h.t.Fatal(err)
	}
	// Lstat reports the link's own mtime, so set the link's, not the target's.
	if err := lutimes(path, mtime); err != nil {
		h.t.Fatal(err)
	}
}

func (h *host) generation(n int, target string, created time.Time) {
	h.link(filepath.Join(h.paths.ProfilesDir, fmt.Sprintf("system-%d-link", n)), target, created)
}

// standard builds a host that booted generation 22 and has since switched
// to 24, the "pending reboot" state.
func standard(t *testing.T) *host {
	h := newHost(t)
	h.generation(22, gen22, time.Unix(1_700_000_000, 0))
	h.generation(23, gen23, time.Unix(1_700_100_000, 0))
	h.generation(24, gen24, time.Unix(1_700_200_000, 0))
	h.link(h.paths.SystemProfile, "system-24-link", time.Unix(1_700_200_005, 0))
	h.link(h.paths.CurrentSystem, gen24, time.Unix(1_700_200_010, 0))
	h.link(h.paths.BootedSystem, gen22, time.Unix(1_700_000_010, 0))
	return h
}

func TestReadPendingReboot(t *testing.T) {
	h := standard(t)
	// Noise the collector must ignore.
	h.link(filepath.Join(h.paths.ProfilesDir, "system-abc-link"), gen23, time.Now())
	h.link(filepath.Join(h.paths.ProfilesDir, "default-1-link"), gen23, time.Now())
	if err := os.WriteFile(filepath.Join(h.paths.ProfilesDir, "per-user"), nil, 0o644); err != nil {
		t.Fatal(err)
	}

	got, err := Read(h.paths)
	if err != nil {
		t.Fatal(err)
	}
	want := Info{
		GenerationCount:            3,
		CurrentGeneration:          24,
		BootedGeneration:           22,
		CurrentGenerationTimestamp: 1_700_200_000,
		LastSwitchTimestamp:        1_700_200_005,
		BootedIsCurrent:            false,
		CurrentSystem:              filepath.Base(gen24),
		BootedSystem:               filepath.Base(gen22),
		CurrentVersion:             "27.05",
		BootedVersion:              "26.11",
	}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("Read =\n%+v\nwant\n%+v", got, want)
	}
}

func TestReadBootedIsCurrent(t *testing.T) {
	h := newHost(t)
	h.generation(5, gen24, time.Unix(1_700_000_000, 0))
	h.link(h.paths.SystemProfile, "system-5-link", time.Unix(1_700_000_001, 0))
	h.link(h.paths.CurrentSystem, gen24, time.Now())
	h.link(h.paths.BootedSystem, gen24, time.Now())

	got, err := Read(h.paths)
	if err != nil {
		t.Fatal(err)
	}
	if !got.BootedIsCurrent || got.CurrentGeneration != 5 || got.BootedGeneration != 5 {
		t.Fatalf("unexpected reading: %+v", got)
	}
}

// After `nixos-rebuild test`, /run/current-system points at a system that
// has no generation link. The original homelab-metrics failed the whole
// reading here, so every NixOS metric vanished until the next switch.
func TestReadDuringTestActivation(t *testing.T) {
	h := newHost(t)
	h.generation(24, gen24, time.Unix(1_700_200_000, 0))
	h.link(h.paths.SystemProfile, "system-24-link", time.Unix(1_700_200_005, 0))
	h.link(h.paths.CurrentSystem, test, time.Now())
	h.link(h.paths.BootedSystem, gen24, time.Now())

	got, err := Read(h.paths)
	if err != nil {
		t.Fatal(err)
	}
	if got.CurrentGeneration != 0 || got.CurrentGenerationTimestamp != 0 ||
		got.BootedGeneration != 24 || got.BootedIsCurrent || got.CurrentVersion != "27.05" {
		t.Fatalf("unexpected reading: %+v", got)
	}
}

// The booted generation can be garbage-collected while the host stays up.
func TestReadBootedGenerationCollected(t *testing.T) {
	h := newHost(t)
	h.generation(24, gen24, time.Unix(1_700_200_000, 0))
	h.link(h.paths.SystemProfile, "system-24-link", time.Now())
	h.link(h.paths.CurrentSystem, gen24, time.Now())
	h.link(h.paths.BootedSystem, gen22, time.Now())

	got, err := Read(h.paths)
	if err != nil {
		t.Fatal(err)
	}
	if got.BootedGeneration != 0 || got.CurrentGeneration != 24 || got.BootedVersion != "26.11" {
		t.Fatalf("unexpected reading: %+v", got)
	}
}

// Rolling back to an older configuration can leave two links to one store
// path; the newest generation is reported.
func TestReadDuplicateTargetsPickNewest(t *testing.T) {
	h := newHost(t)
	h.generation(22, gen22, time.Unix(1_700_000_000, 0))
	h.generation(23, gen24, time.Unix(1_700_100_000, 0))
	h.generation(25, gen22, time.Unix(1_700_300_000, 0))
	h.link(h.paths.SystemProfile, "system-25-link", time.Now())
	h.link(h.paths.CurrentSystem, gen22, time.Now())
	h.link(h.paths.BootedSystem, gen22, time.Now())

	got, err := Read(h.paths)
	if err != nil {
		t.Fatal(err)
	}
	if got.CurrentGeneration != 25 || got.CurrentGenerationTimestamp != 1_700_300_000 {
		t.Fatalf("unexpected reading: %+v", got)
	}
}

func TestReadFailures(t *testing.T) {
	cases := map[string]func(h *host){
		"missing profiles dir": func(h *host) {
			if err := os.Remove(h.paths.ProfilesDir); err != nil {
				h.t.Fatal(err)
			}
		},
		"no generations": func(h *host) {
			h.link(h.paths.SystemProfile, "system-1-link", time.Now())
			h.link(h.paths.CurrentSystem, gen24, time.Now())
			h.link(h.paths.BootedSystem, gen24, time.Now())
		},
		"current outside the store": func(h *host) {
			h.generation(1, gen24, time.Now())
			h.link(h.paths.SystemProfile, "system-1-link", time.Now())
			h.link(h.paths.CurrentSystem, "/tmp/elsewhere", time.Now())
			h.link(h.paths.BootedSystem, gen24, time.Now())
		},
		"booted missing": func(h *host) {
			h.generation(1, gen24, time.Now())
			h.link(h.paths.SystemProfile, "system-1-link", time.Now())
			h.link(h.paths.CurrentSystem, gen24, time.Now())
		},
	}
	for name, setup := range cases {
		t.Run(name, func(t *testing.T) {
			h := newHost(t)
			setup(h)
			if _, err := Read(h.paths); err == nil {
				t.Fatal("expected an error")
			}
		})
	}
}

func TestVersion(t *testing.T) {
	for path, want := range map[string]string{
		gen22: "26.11",
		"/nix/store/abc-nixos-system-my-web-host-25.05.20250101.0000000": "25.05",
		"/nix/store/abc-nixos-system-deneb-26.11pre123456.abcdef":        "26.11",
		"/nix/store/abc-nixos-system-deneb-unstable.abc":                 "unknown",
		"/nix/store/abc-nixos-system-deneb-26.11":                        "26.11",
		"/nix/store/abc-nixos-system-deneb":                              "unknown",
		"/nix/store/abc-home-manager-generation":                         "unknown",
		"":                                                               "unknown",
	} {
		if got := Version(path); got != want {
			t.Errorf("Version(%q) = %q, want %q", path, got, want)
		}
	}
}

func TestCollector(t *testing.T) {
	h := standard(t)
	c := NewCollector(h.paths, slog.New(slog.NewTextHandler(&bytes.Buffer{}, nil)))

	want := `
# HELP herald_nixos_collect_success 1 if the last NixOS generation reading succeeded, 0 if it failed (the nixos_system_* metrics are then absent).
# TYPE herald_nixos_collect_success gauge
herald_nixos_collect_success 1
# HELP nixos_system_booted_is_current Whether /run/booted-system points to the same Nix store system as /run/current-system.
# TYPE nixos_system_booted_is_current gauge
nixos_system_booted_is_current 0
# HELP nixos_system_generation_count Number of NixOS system generations.
# TYPE nixos_system_generation_count gauge
nixos_system_generation_count 3
# HELP nixos_system_generation_current Current NixOS system generation number (0 if the active system isn't a generation, e.g. during nixos-rebuild test).
# TYPE nixos_system_generation_current gauge
nixos_system_generation_current 24
# HELP nixos_system_generation_current_timestamp_seconds Unix timestamp of the current NixOS generation symlink.
# TYPE nixos_system_generation_current_timestamp_seconds gauge
nixos_system_generation_current_timestamp_seconds 1.7002e+09
# HELP nixos_system_info NixOS system information. Value is always 1; details are exposed as labels.
# TYPE nixos_system_info gauge
nixos_system_info{booted_generation="22",booted_is_current="false",booted_system="4nfgq5mliynm02f5fs2cjrs14cfcqw8f-nixos-system-bellatrix-26.11.20261128.8ce6465",booted_version="26.11",current_generation="24",current_system="lsza3f5rbjwq9il90i78b2103jmi8cin-nixos-system-bellatrix-27.05.20261226.abcdef0",current_version="27.05"} 1
# HELP nixos_system_last_switch_timestamp_seconds Unix timestamp of the last NixOS system profile switch.
# TYPE nixos_system_last_switch_timestamp_seconds gauge
nixos_system_last_switch_timestamp_seconds 1.700200005e+09
`
	if err := testutil.CollectAndCompare(c, strings.NewReader(want)); err != nil {
		t.Fatal(err)
	}
}

func TestCollectorFailureReportsOnlySuccessGauge(t *testing.T) {
	h := newHost(t)
	var logs bytes.Buffer
	c := NewCollector(h.paths, slog.New(slog.NewTextHandler(&logs, nil)))

	want := `
# HELP herald_nixos_collect_success 1 if the last NixOS generation reading succeeded, 0 if it failed (the nixos_system_* metrics are then absent).
# TYPE herald_nixos_collect_success gauge
herald_nixos_collect_success 0
`
	for range 3 {
		if err := testutil.CollectAndCompare(c, strings.NewReader(want)); err != nil {
			t.Fatal(err)
		}
	}
	// The same failure on every scrape is logged once, not once per scrape.
	if n := strings.Count(logs.String(), "NixOS generation reading failed"); n != 1 {
		t.Fatalf("logged the failure %d times:\n%s", n, logs.String())
	}

	// Recovery is logged once too.
	h.generation(1, gen24, time.Now())
	h.link(h.paths.SystemProfile, "system-1-link", time.Now())
	h.link(h.paths.CurrentSystem, gen24, time.Now())
	h.link(h.paths.BootedSystem, gen24, time.Now())
	if n := testutil.CollectAndCount(c, "nixos_system_info"); n != 1 {
		t.Fatalf("expected nixos_system_info after recovery, got %d series", n)
	}
	if !strings.Contains(logs.String(), "recovered") {
		t.Fatalf("recovery not logged:\n%s", logs.String())
	}
}
