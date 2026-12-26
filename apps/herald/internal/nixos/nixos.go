// Package nixos exposes the host's NixOS system generations as Prometheus
// metrics: which generation is active, which one the host booted, and
// whether they differ (a switch that is waiting for a reboot).
//
// It only reads symlinks, so it works unprivileged as long as the Nix
// profile directory and /run are visible (in a container: mounted
// read-only at the same paths).
package nixos

import (
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"

	"github.com/prometheus/client_golang/prometheus"
)

// Paths are the filesystem locations the collector reads. Tests point them
// at a temporary directory; production uses DefaultPaths.
type Paths struct {
	// ProfilesDir holds the system-<N>-link generation symlinks.
	ProfilesDir string
	// SystemProfile is the "system" symlink, updated on every switch.
	SystemProfile string
	// CurrentSystem points at the active system.
	CurrentSystem string
	// BootedSystem points at the system the host booted into.
	BootedSystem string
}

// DefaultPaths are the standard NixOS locations.
var DefaultPaths = Paths{
	ProfilesDir:   "/nix/var/nix/profiles",
	SystemProfile: "/nix/var/nix/profiles/system",
	CurrentSystem: "/run/current-system",
	BootedSystem:  "/run/booted-system",
}

// Info is one reading of the host's generation state.
type Info struct {
	GenerationCount int
	// CurrentGeneration is the generation /run/current-system belongs to,
	// or 0 when it isn't a generation at all, e.g. during a
	// `nixos-rebuild test` activation.
	CurrentGeneration int
	// BootedGeneration is 0 when the booted system's generation link has
	// since been garbage-collected.
	BootedGeneration int
	// CurrentGenerationTimestamp is when the current generation's link was
	// created, or 0 when CurrentGeneration is 0.
	CurrentGenerationTimestamp int64
	LastSwitchTimestamp        int64
	BootedIsCurrent            bool
	CurrentSystem              string
	BootedSystem               string
	CurrentVersion             string
	BootedVersion              string
}

// Read takes one reading. It fails only when the basics are missing: no
// generation links, or current/booted system links that aren't Nix store
// paths.
func Read(p Paths) (Info, error) {
	entries, err := os.ReadDir(p.ProfilesDir)
	if err != nil {
		return Info{}, fmt.Errorf("reading %s: %w", p.ProfilesDir, err)
	}
	names := make([]string, 0, len(entries))
	for _, e := range entries {
		names = append(names, e.Name())
	}
	generations := generationNumbers(names)
	if len(generations) == 0 {
		return Info{}, fmt.Errorf("no system-<N>-link generations in %s", p.ProfilesDir)
	}

	current, err := readStoreLink(p.CurrentSystem)
	if err != nil {
		return Info{}, err
	}
	booted, err := readStoreLink(p.BootedSystem)
	if err != nil {
		return Info{}, err
	}

	switched, err := os.Lstat(p.SystemProfile)
	if err != nil {
		return Info{}, fmt.Errorf("reading %s: %w", p.SystemProfile, err)
	}

	info := Info{
		GenerationCount:     len(generations),
		LastSwitchTimestamp: switched.ModTime().Unix(),
		BootedIsCurrent:     current == booted,
		CurrentSystem:       filepath.Base(current),
		BootedSystem:        filepath.Base(booted),
		CurrentVersion:      Version(current),
		BootedVersion:       Version(booted),
	}

	// Generations are sorted, so when several links point at the same
	// store path (switching back to an older config) the newest wins.
	for _, gen := range generations {
		link := filepath.Join(p.ProfilesDir, fmt.Sprintf("system-%d-link", gen))
		target, err := readStoreLink(link)
		if err != nil {
			continue // a broken link shouldn't hide every other metric
		}
		if target == booted {
			info.BootedGeneration = gen
		}
		if target == current {
			st, err := os.Lstat(link)
			if err != nil {
				return Info{}, fmt.Errorf("reading %s: %w", link, err)
			}
			info.CurrentGeneration = gen
			info.CurrentGenerationTimestamp = st.ModTime().Unix()
		}
	}

	return info, nil
}

// generationNumbers returns the N of every "system-<N>-link" name, sorted.
func generationNumbers(names []string) []int {
	var gens []int
	for _, name := range names {
		raw, ok := strings.CutPrefix(name, "system-")
		if !ok {
			continue
		}
		raw, ok = strings.CutSuffix(raw, "-link")
		if !ok {
			continue
		}
		n, err := strconv.Atoi(raw)
		if err != nil || n < 1 {
			continue
		}
		gens = append(gens, n)
	}
	sort.Ints(gens)
	return gens
}

func readStoreLink(path string) (string, error) {
	target, err := os.Readlink(path)
	if err != nil {
		return "", fmt.Errorf("reading symlink %s: %w", path, err)
	}
	if !strings.HasPrefix(target, "/nix/store/") {
		return "", fmt.Errorf("symlink %s points outside the Nix store: %s", path, target)
	}
	return target, nil
}

// Version extracts the NixOS release ("26.11") from a system store path
// such as /nix/store/<hash>-nixos-system-deneb-26.11.20261128.8ce6465. The
// release is the last dash-separated part, so hostnames containing dashes
// work too. Returns "unknown" when the path doesn't look like that.
func Version(storePath string) string {
	base := filepath.Base(storePath)
	_, rest, ok := strings.Cut(base, "-nixos-system-")
	if !ok {
		return "unknown"
	}
	idx := strings.LastIndex(rest, "-")
	if idx < 0 {
		return "unknown"
	}
	parts := strings.Split(rest[idx+1:], ".")
	if len(parts) < 2 {
		return "unknown"
	}
	// Pre-release builds look like "26.11pre123456.abcdef"; keep "26.11".
	major, minor := parts[0], leadingDigits(parts[1])
	if major == "" || leadingDigits(major) != major || minor == "" {
		return "unknown"
	}
	return major + "." + minor
}

func leadingDigits(s string) string {
	for i, r := range s {
		if r < '0' || r > '9' {
			return s[:i]
		}
	}
	return s
}

// Collector is a prometheus.Collector that takes a fresh reading on every
// scrape.
type Collector struct {
	paths  Paths
	logger *slog.Logger

	success        *prometheus.Desc
	genCount       *prometheus.Desc
	currentGen     *prometheus.Desc
	currentGenTime *prometheus.Desc
	lastSwitchTime *prometheus.Desc
	bootedCurrent  *prometheus.Desc
	info           *prometheus.Desc

	mu      sync.Mutex
	lastErr string
}

// NewCollector creates a collector reading from p.
//
// The nixos_system_* names and nixos_system_info's labels are a contract
// with the dashboard and the alert rules (see docs/contracts.md).
func NewCollector(p Paths, logger *slog.Logger) *Collector {
	return &Collector{
		paths:  p,
		logger: logger,
		success: prometheus.NewDesc("herald_nixos_collect_success",
			"1 if the last NixOS generation reading succeeded, 0 if it failed (the nixos_system_* metrics are then absent).", nil, nil),
		genCount: prometheus.NewDesc("nixos_system_generation_count",
			"Number of NixOS system generations.", nil, nil),
		currentGen: prometheus.NewDesc("nixos_system_generation_current",
			"Current NixOS system generation number (0 if the active system isn't a generation, e.g. during nixos-rebuild test).", nil, nil),
		currentGenTime: prometheus.NewDesc("nixos_system_generation_current_timestamp_seconds",
			"Unix timestamp of the current NixOS generation symlink.", nil, nil),
		lastSwitchTime: prometheus.NewDesc("nixos_system_last_switch_timestamp_seconds",
			"Unix timestamp of the last NixOS system profile switch.", nil, nil),
		bootedCurrent: prometheus.NewDesc("nixos_system_booted_is_current",
			"Whether /run/booted-system points to the same Nix store system as /run/current-system.", nil, nil),
		info: prometheus.NewDesc("nixos_system_info",
			"NixOS system information. Value is always 1; details are exposed as labels.",
			[]string{"current_system", "booted_system", "current_generation", "booted_generation",
				"current_version", "booted_version", "booted_is_current"}, nil),
	}
}

// Describe implements prometheus.Collector.
func (c *Collector) Describe(ch chan<- *prometheus.Desc) {
	for _, d := range []*prometheus.Desc{c.success, c.genCount, c.currentGen, c.currentGenTime,
		c.lastSwitchTime, c.bootedCurrent, c.info} {
		ch <- d
	}
}

// Collect implements prometheus.Collector.
func (c *Collector) Collect(ch chan<- prometheus.Metric) {
	info, err := Read(c.paths)
	c.logOutcome(err)
	if err != nil {
		ch <- prometheus.MustNewConstMetric(c.success, prometheus.GaugeValue, 0)
		return
	}

	gauge := func(d *prometheus.Desc, v float64, labels ...string) {
		ch <- prometheus.MustNewConstMetric(d, prometheus.GaugeValue, v, labels...)
	}
	gauge(c.success, 1)
	gauge(c.genCount, float64(info.GenerationCount))
	gauge(c.currentGen, float64(info.CurrentGeneration))
	gauge(c.currentGenTime, float64(info.CurrentGenerationTimestamp))
	gauge(c.lastSwitchTime, float64(info.LastSwitchTimestamp))
	gauge(c.bootedCurrent, boolFloat(info.BootedIsCurrent))
	gauge(c.info, 1,
		info.CurrentSystem,
		info.BootedSystem,
		strconv.Itoa(info.CurrentGeneration),
		strconv.Itoa(info.BootedGeneration),
		info.CurrentVersion,
		info.BootedVersion,
		strconv.FormatBool(info.BootedIsCurrent),
	)
}

// logOutcome logs a failure once, and the recovery once, instead of on
// every scrape.
func (c *Collector) logOutcome(err error) {
	c.mu.Lock()
	defer c.mu.Unlock()
	switch {
	case err != nil && err.Error() != c.lastErr:
		c.logger.Warn("NixOS generation reading failed", "error", err)
		c.lastErr = err.Error()
	case err == nil && c.lastErr != "":
		c.logger.Info("NixOS generation reading recovered")
		c.lastErr = ""
	}
}

func boolFloat(v bool) float64 {
	if v {
		return 1
	}
	return 0
}
