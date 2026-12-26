# Allan's Home Lab

## Overview

A GitOps-driven homelab centered on NixOS host management, with supporting workflows for appliance and Linux VMs — all driven from a unified TOML inventory.

---

## Restructure Plan

> **Status: planned.** This section tracks turning this repository into a monorepo for the homelab and the apps that run on it. Remove it once Phase 4 is done.

Today the homelab spans four repositories. A single app change means a commit and tag in the app repo, a CI image build, a bump PR here, and a `nixos-switch`. The goal is one repository, with each project in its own folder and released on its own.

| Today | Language | Becomes |
|---|---|---|
| `allans-home-lab` (this repo) | Nix, Terraform, Ansible, OpenSCAD | `infra/`, `hardware/`, `docs/` |
| `homelab-metrics` | Go | `apps/metrics/` |
| `homelab-watchman` | Java | `apps/watchman/` |
| `homelab-dashboard` | Rust | `apps/operator/` (renamed) |

The three apps use three different languages on purpose, to get hands-on with each one.

### Target Layout

```
allans-home-lab/
├── README.md  CLAUDE.md  Justfile      root Justfile: `mod infra`, `mod hardware`, `mod metrics`, ...
├── renovate.json  .sops.yaml  .gitignore
├── .github/workflows/                  one path-filtered workflow per project
├── docs/
│   ├── contracts.md                    interfaces between projects (metrics, labels, APIs)
│   └── releasing.md                    versioning and tag scheme
├── infra/                              everything that is in this repo today, minus hardware
│   ├── Justfile  CLAUDE.md  docs/
│   ├── inventory/  nixos/  linux/  appliance/  shared/  dotfiles/  artifacts/
├── hardware/                           OpenSCAD rack parts
│   ├── Justfile  CLAUDE.md  README.md  docs/
│   ├── lib/  rack-10in/  fonts/  scripts/  reference/
└── apps/
    ├── metrics/                        Go: standalone exporter, rarely changes
    ├── watchman/                       Java: dependency bumps, later ops data and security
    └── operator/                       Rust: Leptos UI + thin Axum server
```

### Decisions

- **All repositories are public.**
- **Semantic versioning, per app.**
  - Git tags are `<app>/vX.Y.Z` (e.g. `watchman/v1.2.0`). Images are tagged `X.Y.Z`, `X.Y`, `X` and `latest`.
  - Every app starts at `1.0.0`.
  - Major means a breaking change to what consumers rely on: watchman's API or config, operator's deployment env or auth flow, a renamed or removed metric.
  - `infra/` and `hardware/` aren't versioned; a deploy is a commit.
- **App history isn't carried over.** Each app comes in as a fresh copy, and its old repository is archived with a README pointing here. This repository keeps its own history, since its files are moved in place.
- **Image names:** `allanelewis/homelab-metrics` and `allanelewis/homelab-watchman` stay. `allanelewis/homelab-operator` is new, and `allanelewis/homelab-dashboard` is retired.
- **Renovate and watchman both bumping image refs is intentional.** Renovate acts as a cross-check that watchman is behaving consistently. Merge the watchman PR and let Renovate close its own.

### Phase 0 — Reshape this repository into `infra/`, `hardware/`, `docs/`

**Prerequisites**

1. Merge `feature/january-2027`. Delete `feature/3d-printing`, which is already fully merged. Let open bot PRs merge or close; the bots will recreate them against the new paths.
2. Ship one last calendar-versioned watchman release from its old repository. It needs two changes:
   - **A configurable scan root** (default: repository root). The fixed paths in `NodeExporterVersionExtractor`, `AuthentikVersionExtractor`, `ImmichVersionExtractor` and `LinuxComposeImageRefExtractor` (`SCAN_ROOT = "linux"`) become relative to it. Without this, those extractors find nothing as soon as the move lands on `main`.
   - **A version guard for `allanelewis/*` images,** so the old calendar tags (`v2026.12.7`) don't sort above the new semver tags (`1.0.0`). Add a matching Renovate `allowedVersions` rule for the same images.

**Move**

3. Move `inventory/`, `nixos/`, `linux/`, `appliance/`, `shared/`, `dotfiles/`, `artifacts/`, the `Justfile`, and `docs/{nixos,linux,appliances,operations}.md` under `infra/`. Move `docs/hardware.md` to `hardware/docs/`.
4. Fix what the move breaks:
   - Three scripts set `REPO_ROOT` from `git rev-parse --show-toplevel`, which will now point at the repository root instead of `infra/`: `nixos/scripts/vm-template.sh`, `linux/scripts/vm-template-ubuntu.sh` and `appliance/scripts/vm-template.sh`.
   - `.gitignore`:
     - Re-anchor rules like `/nixos/**`, `/linux/**`, `/appliance/**` and `/inventory/...` under `/infra/`, and drop the stale `/infra/os/...` rules.
     - Limit the global `*.json` and `*.lock` ignores to `infra/`. Otherwise they will hide `Cargo.lock` and `openapi.json` once the apps arrive.
   - `.sops.yaml`: limit `path_regex` to `^infra/`.
   - Fix relative links in all docs, including the broken `docs/legacy.md` link in this README.
5. Add a root `Justfile` that loads `infra/Justfile` and a new `hardware/Justfile` (`hw-render` moves there) as modules. Recipe names stay the same: `just infra nixos-switch deneb`, `just hardware hw-render`.
6. Docs:
   - New root `README.md` with a map of the repository, keeping this plan until it's done.
   - Root `CLAUDE.md` with the map and links.
   - `infra/CLAUDE.md` gets today's `CLAUDE.md` without its hardware section, which moves into `hardware/CLAUDE.md`.
   - `docs/contracts.md` records the contracts that already exist: Gatus `slo_*` labels, the `homelab_slo_*` recording rules, `homelab_task_*` metrics, and a placeholder for the operator↔watchman API.
   - `docs/releasing.md` records the semver and tag scheme above. It's a stub until Phase 1.
7. Point the deployed watchman's scan root at `infra/` in the same change, and switch its host right after merging.

**Done when**

- `just infra all-inventory-build` passes, `just infra nixos-check <host>` passes for every host, and a Terraform dry run is clean for one VM.
- `just hardware hw-render` renders cleanly.
- `nixos-test` and then `nixos-switch` work on one host from the new layout.
- A watchman dry-run scan reports the same set of dependencies as before the move, and Renovate's dependency dashboard matches.

### Phase 1 — `homelab-metrics` → `apps/metrics/`

Metrics goes first because it's the smallest and changes least. It proves the app pattern (folder, CI, tags, publishing, bot pickup) before the bigger apps.

1. Copy the source into `apps/metrics/`. Change the module path to `github.com/allan-lewis/allans-home-lab/apps/metrics`, and add a `version` variable set with `-ldflags`.
2. Add `apps/metrics/Justfile` (build, test, run, image) and `CLAUDE.md`, and add `mod metrics` to the root `Justfile`.
3. Add `.github/workflows/metrics.yml`:
   - On PRs and pushes touching `apps/metrics/**`: `go test` and `docker build`.
   - On a `metrics/v*` tag: build and push the image tags.
   - Add the Docker Hub credentials as repository secrets, shared by all apps.
4. Fill in `docs/releasing.md` with the real flow.
5. Tag `metrics/v1.0.0`. Merge watchman's bump PR, which covers both the Nix module and the Ansible compose template. Then switch or converge the hosts that run it.
6. Archive `homelab-metrics` and remove it from bellatrix's `devCheckouts` list in the `devops` profile.

**Done when** every host runs `homelab-metrics:1.0.0` by digest, Prometheus still scrapes `homelab_public_ip_*`, and a change that only touches `infra/` doesn't trigger the metrics workflow.

### Phase 2 — `homelab-watchman` → `apps/watchman/`

1. Copy the source and `docs/` into `apps/watchman/`. Add a `Justfile` wrapping `./gradlew`, update `CLAUDE.md` (it currently says there is no Justfile), and add `mod watchman` at the root. Check that the new `.gitignore` keeps the Gradle wrapper and ignores `build/`, `.gradle/`, `data/` and `.logs/`.
2. Make `infra/` the default scan root and remove the override from its Nix config.
3. Point the release-notes lookup for `allanelewis/*` images at this repository's `<app>/v*` tags instead of the archived repositories.
4. Add `.github/workflows/watchman.yml`:
   - Run `compileJava test bootBuildImage` on path changes.
   - Publish on a `watchman/v*` tag, with `APP_VERSION` taken from the tag minus its prefix.
5. Tag `watchman/v1.0.0`. Watchman bumps itself; merge and switch.
6. Archive `homelab-watchman` and remove it from bellatrix's `devCheckouts` list.

**Done when** scheduled scans run on `1.0.0`, `/api/metrics` shows no new error stages, and bump PRs for third-party images keep arriving.

### Phase 3 — `homelab-dashboard` → `apps/operator/`

1. Copy the source into `apps/operator/`.
   - Rename the crate (and its wasm binary) from `homelab-dashboard` to `homelab-operator`; the `server` binary keeps its name.
   - Add a `Justfile` (`trunk build`, run the server under Doppler, tests, image) and add `mod operator` at the root.
   - Carry over `CLAUDE.md`, fixing its outdated CI notes, and check that `Cargo.lock` is tracked.
2. Rename in `infra/`: the `homelab-dashboard` NixOS profile and container module become `homelab-operator`, the image becomes `allanelewis/homelab-operator`, and the sops env file is renamed with them.
   - Keep the public hostname, the Authentik redirect URIs and the `HOMELAB_DASHBOARD_*` env var names for now. Renaming those is a separate, later change.
3. Add `.github/workflows/operator.yml` (`cargo test --bin server` and `docker build`; publish on an `operator/v*` tag).
4. Tag `operator/v1.0.0`. Change the image ref in Nix by hand, since the bots won't follow a new image name, then switch `pollux`.
5. Archive `homelab-dashboard` and remove it from bellatrix's `devCheckouts` list. Leave its images on Docker Hub.

**Done when** the public status page and the Authentik login both work on `pollux` from `homelab-operator:1.0.0`, and the next operator release gets bumped by the bots.

### Phase 4 — Clean up

1. Delete the old calendar-versioned tags for `homelab-metrics` and `homelab-watchman` from Docker Hub, then remove the version guards from Renovate and watchman.
2. Remove this section from the README and make sure `docs/releasing.md` and `docs/contracts.md` are current.

### After the Move

These are separate efforts, listed here only for direction:

- Move data gathering (Prometheus, Alertmanager, Gatus) out of operator's Axum server into watchman, one endpoint at a time.
- Make watchman's generated `apps/watchman/openapi.json` the operator↔watchman contract, checked in CI on both sides.
- Move security into watchman. Operator keeps handling sessions at first, then forwards the Authentik token so watchman authorizes every call.
- Add operations views (scan runs, bump PRs, per-host state), then actions, ending with NixOS `test`/`switch` triggered from operator.
- Revisit auto-deploy, and consider building the apps with Nix from this repository instead of going through Docker Hub.

---

## Documentation

- **[NixOS](docs/nixos.md)**  
  End-to-end management of NixOS hosts, including VM and bare metal workflows, rebuild strategies, and secrets handling.

- **[Appliances](docs/appliances.md)**  
  Managing Home Assistant and TrueNAS VMs using disk capture, templates, and Terraform-driven lifecycle.

- **[Linux VMs](docs/linux.md)**  
  Arch and Ubuntu virtual machines provisioned with Terraform and configured using Ansible.

- **[Hardware](docs/hardware.md)**  
  3D-printed rack panels and mounts, maintained as parametric OpenSCAD source.

- **[Operations](docs/operations.md)**  
  Command reference and common workflows for running and maintaining the homelab.

---

## What This Project Does

This project provides a structured system for managing homelab infrastructure with a strong emphasis on reproducibility and rebuildability.

Core capabilities:

- NixOS remote build and deployment (bare metal and virtual machines)
- Appliance VM lifecycle management using Proxmox and Terraform
- Linux VM management using Ansible (mostly non-production/experimental use)
- Inventory-driven configuration generation (TOML → tool-specific configs)

---

## Core Model

This project is built around two core ideas: separation of concerns and inventory-driven design.

### Separation of Concerns

Infrastructure is intentionally split into distinct areas:

- Infrastructure: virtual machines, disks, networking
- System: operating system configuration (primarily NixOS)
- Workloads: applications and services running on hosts

Each area has a clear responsibility and avoids overlap. This keeps systems easier to reason about and rebuild.

### Inventory-Driven Design

All host definitions live in the [`inventory/`](inventory/) directory as TOML files.

- The inventory is the single source of truth
- Tool-specific configurations (Terraform, Ansible, NixOS inputs) are generated from it
- No tool owns configuration — they consume derived state

This ensures consistency across systems and prevents configuration drift between tools.

---

## Primary Focus: NixOS Host Management

The primary focus of this project is managing hosts using NixOS.

Hosts are defined in the inventory and rendered into NixOS configurations, which are then built and deployed remotely.

This applies to:

- Bare metal systems
- Proxmox virtual machines

Key characteristics of this approach:

- Declarative system configuration
- Remote builds and deployments
- Rebuild-first workflows instead of manual mutation
- Minimal per-host drift over time

The goal is to make rebuilding a host straightforward, predictable, and preferred over debugging configuration drift.

For more details, see:

- [`nixos/`](nixos/)
- [`docs/nixos.md`](docs/nixos.md)

---

## Appliance VM Management (Proxmox + Terraform)

Appliance VMs are managed separately from NixOS hosts and live under the [`appliance/`](appliance/) directory.

These include systems such as:

- Home Assistant
- TrueNAS
- Other specialized, non-NixOS workloads

Typical workflow:

- Export or capture boot disks from existing systems
- Convert disks into reusable templates
- Use Terraform with Proxmox to instantiate and manage VMs

This approach treats appliances as reproducible infrastructure while respecting their need to run outside the NixOS model.

For more details, see:

- [`docs/appliances.md`](docs/appliances.md)

---

## Linux VM Management (Ansible)

Linux hosts (primarily Arch and Ubuntu) are managed under the [`linux/`](linux/) directory using Ansible.

These systems are retained for:

- Experimentation
- Compatibility testing
- Non-critical workloads

This is no longer the primary approach for managing infrastructure. NixOS has replaced it for most production use cases.

For more details, see:

- [`docs/legacy.md`](docs/legacy.md)

---

## Operations & Tooling

The project is operated through a combination of:

- The [`Justfile`](Justfile) as the primary interface
- Supporting scripts located alongside the features they support
- Tool-specific workflows (NixOS rebuilds, Terraform applies, Ansible runs)

A typical flow looks like:

1. Update inventory
2. Generate or render configuration
3. Apply changes using the appropriate tool

Commands are intentionally routed through the Justfile to keep workflows consistent.

For more details, see:

- [`docs/operations.md`](docs/operations.md)

---

## Repository Structure

The repository is organized around the core areas of responsibility:

- [`inventory/`](inventory/) — Source of truth (TOML host definitions)
- [`nixos/`](nixos/) — NixOS configurations and modules
- [`appliance/`](appliance/) — Appliance VM workflows and definitions
- [`linux/`](linux/) — Legacy Ansible-based systems
- [`shared/`](shared/) — Cross-cutting logic and templates
- [`docs/`](docs/) — Detailed documentation
- [`dotfiles/`](dotfiles/) — Configuration files used across all operating systems
- [`hardware/`](hardware/) — 3D-printable parts as OpenSCAD source
- [`Justfile`](Justfile) — Operational entry point

---

## Documentation

The README provides a high-level overview.

For more detailed information:

- NixOS → [`docs/nixos.md`](docs/nixos.md)
- Appliances → [`docs/appliances.md`](docs/appliances.md)
- Legacy → [`docs/legacy.md`](docs/legacy.md)
- Hardware → [`docs/hardware.md`](docs/hardware.md)
- Operations → [`docs/operations.md`](docs/operations.md)

Start here for context, then move into the relevant section based on what you are trying to do.

---

## Design Principles

- Git is the source of truth
- Inventory drives all configuration
- Rebuild over mutation
- Clear separation of concerns

The system is designed to make infrastructure predictable, repeatable, and easy to rebuild.
