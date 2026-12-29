# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository map

allans-home-lab is the homelab's monorepo: its infrastructure and the three apps that watch and run it. Start with the root [README](README.md) and [docs/architecture.md](docs/architecture.md). Each project has its own `CLAUDE.md`, so read the one for the folder you're working in.

| Folder | What it is | Entry point |
|---|---|---|
| `infra/` | GitOps homelab infrastructure: TOML inventory, NixOS hosts, Terraform, Ansible, appliance pipelines | `infra/CLAUDE.md`, `just infra <recipe>` |
| `docs/` | Docs that span projects: [architecture](docs/architecture.md), [development](docs/development.md), [releasing](docs/releasing.md), [contracts](docs/contracts.md), and [maintenance](docs/maintenance/README.md) (the monthly checklist and its records) | |
| `apps/herald/` | herald (Go): per-host exporter for public IP and NixOS generation metrics | `apps/herald/CLAUDE.md`, `just herald <recipe>` |
| `apps/watchman/` | watchman (Java, Spring Boot): the API behind operator. It gathers operations data and owns authorization | `apps/watchman/CLAUDE.md`, `just watchman <recipe>` |
| `apps/operator/` | operator (Rust): the web UI, with a public status page and Authentik-protected operations pages | `apps/operator/CLAUDE.md`, `just operator <recipe>` |

The 3D-printed rack parts that used to live in `hardware/` are now in their own repository, [`allan-lewis/3d-printing`](https://github.com/allan-lewis/3d-printing), under `rack-hardware/`.

## Working across projects

- **The root `Justfile` only loads each project's `Justfile` as a module.** Recipes run in their own project's folder, so `just infra nixos-check deneb` from the root is the same as `just nixos-check deneb` inside `infra/`. Run `just` to list everything.
- **Before changing something another project consumes, check `docs/contracts.md`.** Examples: Gatus `slo_*` labels, the `homelab_slo_*` recording rules, `homelab_task_*` metrics, and exporter metric names.
- **Secrets:** sops rules in `.sops.yaml` apply only under `infra/`. Most `infra` recipes run under Doppler.
- **Before changing watchman's API, read the compatibility rules** in `docs/contracts.md` and `docs/releasing.md`. `apps/watchman/openapi.json` is checked in CI on both sides.
- **Branches and PRs:** one short-lived branch per PR, to `main`. The user merges. Releases are `<app>/vX.Y.Z` tags on `main` (see `docs/releasing.md`).
- **Switches:** bellatrix and deneb can be switched as needed. Every other host needs explicit approval.
