# Allan's Home Lab — Restructure

This repository is becoming a monorepo for the homelab and the apps that run on it. While that work is under way, this README tracks only the plan and its progress. The previous README, which describes the infrastructure, is preserved in [`docs/overview.md`](docs/overview.md) and becomes `infra/README.md` in Phase 0.

Tick a box in the same PR that finishes the work.

## Why

Today the homelab spans four repositories. A single app change means a commit and tag in the app repo, a CI image build, a bump PR here, and a `nixos-switch`. The goal is one repository, with each project in its own folder and released on its own.

| Today | Language | Becomes |
|---|---|---|
| `allans-home-lab` (this repo) | Nix, Terraform, Ansible, OpenSCAD | `infra/`, `hardware/`, `docs/` |
| `homelab-metrics` | Go | `apps/herald/` (renamed) |
| `homelab-watchman` | Java | `apps/watchman/` |
| `homelab-dashboard` | Rust | `apps/operator/` (renamed) |

The three apps use three different languages on purpose, to get hands-on with each one.

## Target Layout

```
allans-home-lab/
├── README.md  CLAUDE.md  Justfile      root Justfile: `mod infra`, `mod hardware`, `mod herald`, ...
├── renovate.json  .sops.yaml  .gitignore
├── .github/workflows/                  one path-filtered workflow per project
├── docs/
│   ├── contracts.md                    interfaces between projects (metrics, labels, APIs)
│   └── releasing.md                    versioning and tag scheme
├── infra/                              everything that is in this repo today, minus hardware
│   ├── README.md  Justfile  CLAUDE.md  docs/
│   └── inventory/  nixos/  linux/  appliance/  shared/  dotfiles/  artifacts/
├── hardware/                           OpenSCAD rack parts
│   ├── README.md  Justfile  CLAUDE.md  docs/
│   └── lib/  rack-10in/  fonts/  scripts/  reference/
└── apps/
    ├── herald/                         Go: per-host exporter, rarely changes
    ├── watchman/                       Java: dependency bumps, later ops data and security
    └── operator/                       Rust: Leptos UI + thin Axum server
```

## Decisions

- **All repositories are public.**
- **Semantic versioning, per app.**
  - Git tags are `<app>/vX.Y.Z` (e.g. `watchman/v1.2.0`). Images are tagged `X.Y.Z`, `X.Y`, `X` and `latest`.
  - Every app starts at `1.0.0`.
  - Major means a breaking change to what consumers rely on: watchman's API or config, operator's deployment env or auth flow, a renamed or removed metric.
  - `infra/` and `hardware/` aren't versioned; a deploy is a commit.
- **App history isn't carried over.** Each app comes in as a fresh copy, and its old repository is archived with a README pointing here.
- **App personas (final):** each app is named for a person in its role. **herald** runs on each host and announces that host's state, **watchman** watches and gathers, and **operator** is where you act.
- **Image names:** `allanelewis/homelab-watchman` stays. `allanelewis/homelab-herald` and `allanelewis/homelab-operator` are new; `allanelewis/homelab-metrics` and `allanelewis/homelab-dashboard` are retired.
- **Renovate and watchman both bumping image refs in `infra/` is intentional for now.** Renovate acts as a cross-check on watchman. Merge the watchman PR and let Renovate close its own. Under `apps/` and `.github/`, only Renovate updates dependencies, until watchman takes over (Phase 4).
- **Watchman's long-term remit is undecided.** Replacing Renovate entirely looked appealing at first, but seeing how much Renovate does for Go modules alone made rebuilding all of it much less so. This gets decided in Phase 4.
- **Watchman runs from bellatrix, not as a deployed service,** for the foreseeable future. Its NixOS profile isn't imported by any host.

## Working Conventions

- **Branches:** `restructure/<phase>/<goal>`, e.g. `restructure/0/move-infra`.
  - `<goal>` is kebab-case, starts with a verb, and says what the branch achieves.
  - The same scheme applies in the old app repos.
  - One branch per PR, deleted after merge. Never create a bare `restructure/<phase>` branch, because git then refuses every branch underneath it.
- **PR titles:** `Restructure <phase>: <what it does>`.
- **Switches:** bellatrix and deneb can be switched as needed; every other host needs explicit approval.

## Progress

### Phase 0 — Reshape this repository into `infra/`, `hardware/`, `docs/`

- [x] Clean up branches: merge `feature/january-2027` and delete merged branches. The immich bump PR stays open on purpose.
- [x] Give bellatrix the `gh` CLI, using a fine-grained token stored with sops.
- [x] Turn this README into the plan, and preserve the old one in `docs/overview.md` — `restructure/0/codify-plan`
- [x] Ship a last calendar-versioned watchman release (`v2026.12.8`) from `homelab-watchman` — `restructure/0/configurable-scan-root`
  - [x] Make the scan root configurable (default: the repository root). The fixed paths in `NodeExporterVersionExtractor`, `AuthentikVersionExtractor`, `ImmichVersionExtractor` and `LinuxComposeImageRefExtractor` become relative to it.
  - [x] Keep old calendar tags on `allanelewis/*` images (`v2026.12.7`) from sorting above semver tags (`1.0.0`). No guard was needed: watchman only compares same-shape tags, so the two schemes never match. A test pins that down.
  - [x] Store dependency state by repository-relative path. It was keyed by the per-run temp folder, which added a duplicate row per dependency on every scan.
  - [x] Release it.
- [x] Add Renovate rules that keep calendar and semver tags on `allanelewis/*` images apart — `restructure/0/add-version-guard`
- [x] Move everything into `infra/`, `hardware/` and `docs/` — `restructure/0/move-infra`
  - [x] Move `inventory/`, `nixos/`, `linux/`, `appliance/`, `shared/`, `dotfiles/`, `artifacts/`, the `Justfile`, and `docs/{nixos,linux,appliances,operations}.md` under `infra/`. Move `docs/hardware.md` to `hardware/docs/`.
  - [x] Fix the scripts that set `REPO_ROOT` from `git rev-parse --show-toplevel`: `nixos/scripts/vm-template.sh`, `linux/scripts/vm-template-ubuntu.sh` and `appliance/scripts/vm-template.sh`. Also fix `shared/scripts/clean.sh`, which resolved to `shared/` instead of the repository root.
  - [x] Fix `.gitignore`:
    - Re-anchor path rules under `/infra/` and drop the stale `/infra/os/...` rules.
    - Limit the global `*.json` and `*.lock` ignores to `infra/`, so they don't hide `Cargo.lock` or `openapi.json` later.
  - [x] Limit `.sops.yaml`'s `path_regex` to `^infra/`.
  - [x] Add a root `Justfile` that loads `infra/Justfile` and a new `hardware/Justfile` as modules (`just infra nixos-switch deneb`, `just hardware hw-render`).
  - [x] Docs:
    - Turn `docs/overview.md` into `infra/README.md` and fix its links.
    - Root `CLAUDE.md` gets the repository map.
    - `infra/CLAUDE.md` gets today's `CLAUDE.md` without its hardware section, which moves into `hardware/CLAUDE.md`.
    - Start `docs/contracts.md`: Gatus `slo_*` labels, `homelab_slo_*` recording rules, `homelab_task_*` metrics, and a placeholder for the operator↔watchman API.
    - Start `docs/releasing.md` as a stub.
  - [x] Set `HOMELAB_WATCHMAN_SCAN_ROOT=infra` in watchman's container module, for any future deployment.
  - [x] Set `HOMELAB_WATCHMAN_SCAN_ROOT=infra` in Doppler for watchman runs on bellatrix.
- [x] Verify Phase 0:
  - [x] `just infra all-inventory-build` passes, every host evaluates, and each host's system derivation is identical to `main`'s.
  - [x] A Terraform dry run is clean for one VM (deneb: no changes). This needed the provider lock refreshed for `bpg/proxmox` 0.127.0, an existing problem on `main`.
  - [x] `just hardware hw-render` renders all 23 models.
  - [x] `nixos-test` and then `nixos-switch` work on deneb from the new layout.
  - [x] A watchman dry-run scan of this branch with scan root `infra` reports the same 28 dependencies as a scan of `main`.
  - [x] After merge: a full watchman dry-run scan of `main` finds the same 28 dependencies, and Renovate's dependency dashboard lists the same 26 dependencies in the same 18 files, now under `infra/`.
  - [x] A watchman PR edit lands on an `infra/` path: `--apply` moved the open immich bump (#712) onto `infra/nixos/profiles/immich/default.nix`.

### Phase 1 — `homelab-metrics` → `apps/herald/`

Herald goes first because it's the smallest and changes least. It proves the app pattern before the bigger apps.

- [x] Import and rename — `restructure/1/import-herald`
  - [x] Copy into `apps/herald/`. Change the module path to `github.com/allan-lewis/allans-home-lab/apps/herald`, rename the binary and log lines to `homelab-herald`, and add a `version` variable set with `-ldflags`.
  - [x] Add `apps/herald/Justfile`, `README.md` and `CLAUDE.md`, and add `mod herald` to the root `Justfile`.
  - [x] Review the code, fix what's wrong, and add tests. Output on bellatrix is identical to homelab-metrics', plus `herald_build_info` and `herald_nixos_collect_success`.
- [ ] Release from here — `restructure/1/release-herald`
  - [x] Add `.github/workflows/herald.yml`: check and build on changes to `apps/herald/**`, publish `allanelewis/homelab-herald` on `herald/v*` tags.
  - [x] Add shared Docker Hub credentials (`DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`) to Doppler and to this repository's secrets, for every app to use.
  - [x] Fill in `docs/releasing.md` with the real flow.
  - [x] After merge: tag `herald/v1.0.0` and check the published image. `1.0.0`, `1.0`, `1` and `latest` all point to `sha256:f81a9e42…`; it runs non-root and reports version 1.0.0.
- [ ] Deploy it — `restructure/1/deploy-herald`
  - [ ] Rename the NixOS container module (`oci-containers/homelab-metrics` → `homelab-herald`) and the Ansible compose template to match, pinning `homelab-herald:1.0.0` by digest by hand (the bots won't follow a new image name). Keep the metric names (`homelab_public_ip_*`, `nixos_system_*`) and the Prometheus scrape job and labels unchanged.
  - [ ] Have the Ansible role stop and remove the old `homelab-metrics` Compose project, or the new container can't bind port 9102.
  - [ ] After merge: switch every NixOS host and converge the Ansible hosts.
- [ ] Archive `homelab-metrics` and remove it from bellatrix's `devCheckouts`. Leave its images on Docker Hub.
- [ ] Verify: every host runs `homelab-herald:1.0.0` by digest, Prometheus still scrapes `homelab_public_ip_*` and `nixos_system_*`, and a change that only touches `infra/` doesn't trigger the herald workflow.

### Phase 2 — `homelab-watchman` → `apps/watchman/`

- [ ] Import the source — `restructure/2/import-watchman`
  - [ ] Copy the source and `docs/` into `apps/watchman/`. Add a `Justfile` wrapping `./gradlew`, update `CLAUDE.md`, and add `mod watchman` at the root.
  - [ ] Check that `.gitignore` keeps the Gradle wrapper and ignores `build/`, `.gradle/`, `data/` and `.logs/`.
  - [ ] Make `infra/` the default scan root, and remove `HOMELAB_WATCHMAN_SCAN_ROOT` from Doppler and from watchman's container module.
  - [ ] Publish with the shared `DOCKERHUB_*` secrets, and delete `HOMELAB_WATCHMAN_DOCKERHUB_USERNAME` and `HOMELAB_WATCHMAN_DOCKERHUB_TOKEN` from Doppler.
  - [ ] Point the release-notes lookup for `allanelewis/*` images at this repository's `<app>/v*` tags.
- [ ] Release from here — `restructure/2/release-watchman`
  - [ ] Add `.github/workflows/watchman.yml`: `compileJava test bootBuildImage` on changes, publish on `watchman/v*` tags with `APP_VERSION` taken from the tag.
  - [ ] Tag `watchman/v1.0.0` and set the first semver image ref by hand.
- [ ] Archive `homelab-watchman` and remove it from bellatrix's `devCheckouts`.
- [ ] Verify: watchman runs from `apps/watchman/` on bellatrix with the same dependencies as before, and bump PRs for third-party images keep arriving.

### Phase 3 — `homelab-dashboard` → `apps/operator/`

- [ ] Import and rename — `restructure/3/import-operator`
  - [ ] Copy into `apps/operator/`. Rename the crate (and its wasm binary) to `homelab-operator`; the `server` binary keeps its name.
  - [ ] Add a `Justfile` and `mod operator` at the root. Carry over `CLAUDE.md`, fixing its outdated CI notes, and check that `Cargo.lock` is tracked.
  - [ ] Rename the NixOS profile, container module, image and sops env file to `homelab-operator`. Keep the hostname, the Authentik redirect URIs and the `HOMELAB_DASHBOARD_*` env var names for now.
- [ ] Release from here — `restructure/3/release-operator`
  - [ ] Add `.github/workflows/operator.yml`: `cargo test --bin server` and `docker build`, publish on `operator/v*` tags.
  - [ ] Tag `operator/v1.0.0`, set the new image ref in Nix by hand, and switch pollux.
- [ ] Archive `homelab-dashboard` and remove it from bellatrix's `devCheckouts`. Leave its images on Docker Hub.
- [ ] Verify: the public status page and the Authentik login work on pollux from `homelab-operator:1.0.0`, and the bots bump the next operator release.

### Phase 4 — Clean up

- [ ] Delete the old calendar-versioned tags for `homelab-watchman` from Docker Hub — `restructure/4/drop-version-guards`
- [ ] Remove the version-scheme rules from Renovate.
- [ ] Decide watchman's remit alongside Renovate. Rebuilding everything Renovate does (Go modules with `go.sum`, Dockerfile base images, GitHub Actions, Gradle, Cargo) no longer looks worth it. The likely answer is for watchman to focus on what Renovate can't track. To decide:
  - **What only watchman handles today:** versions embedded in Nix let-bindings (`immichVersion`, `authentikVersion`), the `node_exporter` pin in the Ansible role, and Terraform provider floors.
  - **Whether Renovate can take those over too.** For example, a `customManagers` regex with the `github-releases` datasource for the let-bindings. If it can, watchman may not need a dependency role at all, and its future is the ops data and actions work.
  - **Image refs in `.nix` files:** both bots cover them today as a cross-check. Keep the duplication or pick one.
  - **Toolchains stay in step either way:** the `go.mod` `go` line and the Dockerfile builder image move together, whichever bot owns them.
- [ ] Extract `hardware/` into its own 3D printing repository, and remove `mod hardware` from the root `Justfile` — `restructure/4/extract-hardware`
- [ ] Replace this README with a permanent one for the monorepo, and make sure `docs/releasing.md` and `docs/contracts.md` are current.

## After the Restructure

These are separate efforts, listed here only for direction:

- Move data gathering (Prometheus, Alertmanager, Gatus) out of operator's Axum server into watchman, one endpoint at a time.
- Make watchman's generated `apps/watchman/openapi.json` the operator↔watchman contract, checked in CI on both sides.
- Move security into watchman. Operator keeps handling sessions at first, then forwards the Authentik token so watchman authorizes every call.
- Add operations views (scan runs, bump PRs, per-host state), then actions, ending with NixOS `test`/`switch` triggered from operator.
- Revisit auto-deploy, and consider building the apps with Nix from this repository instead of going through Docker Hub.
