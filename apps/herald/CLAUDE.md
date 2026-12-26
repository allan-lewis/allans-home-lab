# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with herald in `apps/herald/`. [README.md](README.md) covers what herald does, its metrics, configuration and how to run it; read it first.

## Commands

```bash
just test          # go test -race ./...
just check         # gofmt check + go vet; run before committing
just run [true]    # serve on 9203 (true adds NixOS metrics; bellatrix is a NixOS host)
just image <ver>   # build homelab-herald:<ver> locally
```

Go comes from the `devops` NixOS profile on bellatrix. There's no per-project dev shell, and none should be added.

**Keep the Go version in step:** the `go` line in `go.mod` (which CI tests with) and the `golang:` builder image in the `Dockerfile` must name the same Go release. Renovate bumps only the Dockerfile, so update both in one change.

## Things to know before changing code

- **Metric names and labels are a contract.** `homelab_public_ip_*` and `nixos_system_*` (including every `nixos_system_info` label) are read by alert rules in `infra/nixos/profiles/prometheus-stack/rules.yaml` and by the dashboard. See `docs/contracts.md`.
  - Adding a metric is fine.
  - Renaming, removing or relabelling one is a major version bump and needs those consumers updated in the same change.
  - herald-internal health metrics use the `herald_` prefix.
- **Keep output identical when refactoring.** Before changing collection code, compare `/metrics` from the old and new builds on bellatrix. That's how the rewrite from homelab-metrics was checked.
  - Bellatrix already runs the deployed herald on 9102, so use another port.
  - The public IP is real data; don't paste it into PRs or commits.
- **Environment variable names predate the rename** (`PORT`, `ENABLE_NIXOS_METRICS`) and are set by the NixOS module and the Ansible template. Don't rename them without updating both.
- **Proxy mode was removed on purpose.** It was unused. `FORWARD_METRICS_URL` is rejected at startup; don't bring the feature back without a real need.
- **No global state.** Collectors register on a registry built in `main.go`'s `newRegistry`, and background work takes a context. The original code registered metrics and started its refresh loop from `init()`, which made it untestable; don't reintroduce that.
- **The NixOS reader must degrade, not fail.**
  - It legitimately sees a current system with no generation link (after `nixos-rebuild test`), and a booted generation that has been garbage-collected. Both report generation `0` rather than an error.
  - Only a missing profiles directory or non-store symlinks fail a reading, and those set `herald_nixos_collect_success` to 0.
- **Log state changes, not every scrape.** Prometheus scrapes often, so log the first failure and the recovery, not each scrape.
- **Tests use fake symlink trees** (`internal/nixos/nixos_test.go`) and `httptest` servers; nothing touches the real host or the network. Use RFC 5737 documentation addresses (`198.51.100.0/24`, `203.0.113.0/24`) in tests, never real ones.
