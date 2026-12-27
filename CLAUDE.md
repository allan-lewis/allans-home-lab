# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository map

allans-home-lab is a monorepo being restructured; the root [README](README.md) is the plan and its progress checklist. Each project has its own `CLAUDE.md`, so read the one for the folder you're working in.

| Folder | What it is | Entry point |
|---|---|---|
| `infra/` | GitOps homelab infrastructure: TOML inventory, NixOS hosts, Terraform, Ansible, appliance pipelines | `infra/CLAUDE.md`, `just infra <recipe>` |
| `docs/` | Docs that span projects: [contracts.md](docs/contracts.md) and [releasing.md](docs/releasing.md) | |
| `apps/herald/` | herald (Go, formerly homelab-metrics): per-host exporter for public IP and NixOS generation metrics | `apps/herald/CLAUDE.md`, `just herald <recipe>` |
| `apps/operator/` | operator (Rust, formerly homelab-dashboard): the web UI, with a public status page and Authentik-protected operations pages | `apps/operator/CLAUDE.md`, `just operator <recipe>` |
| `apps/` (more) | `watchman` (Java) is rebuilt after the restructure | |

The 3D-printed rack parts that used to live in `hardware/` are now in their own repository, [`allan-lewis/3d-printing`](https://github.com/allan-lewis/3d-printing), under `rack-hardware/`.

## Working across projects

- **The root `Justfile` only loads each project's `Justfile` as a module.** Recipes run in their own project's folder, so `just infra nixos-check deneb` from the root is the same as `just nixos-check deneb` inside `infra/`. Run `just` to list everything.
- **Before changing something another project consumes, check `docs/contracts.md`.** Examples: Gatus `slo_*` labels, the `homelab_slo_*` recording rules, `homelab_task_*` metrics, and exporter metric names.
- **Secrets:** sops rules in `.sops.yaml` apply only under `infra/`. Most `infra` recipes run under Doppler.
- **Restructure work** goes on `restructure/<phase>/<goal>` branches, and PR titles start with `Restructure <phase>:`. Tick the README checkbox in the PR that finishes the step.
