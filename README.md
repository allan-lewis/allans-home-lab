# Allan's Home Lab — Restructure

This repository is becoming a monorepo for the homelab and the apps that run on it. While that work is under way, this README tracks only the plan and its progress. The previous README, which describes the infrastructure, is preserved in [`docs/overview.md`](docs/overview.md) and becomes `infra/README.md` in Phase 0.

Tick a box in the same PR that finishes the work.

## Why

Today the homelab spans four repositories. A single app change means a commit and tag in the app repo, a CI image build, a bump PR here, and a `nixos-switch`. The goal is one repository, with each project in its own folder and released on its own.

| Today | Language | Becomes |
|---|---|---|
| `allans-home-lab` (this repo) | Nix, Terraform, Ansible, OpenSCAD | `infra/`, `docs/`; `hardware/` moves to its own `3d-printing` repository |
| `homelab-metrics` | Go | `apps/herald/` (renamed) |
| `homelab-watchman` | Java | retired; rebuilt later as `apps/watchman/` |
| `homelab-dashboard` | Rust | `apps/operator/` (renamed) |

The three apps use three different languages on purpose, to get hands-on with each one.

## Target Layout

```
allans-home-lab/
├── README.md  CLAUDE.md  Justfile      root Justfile: `mod infra`, `mod herald`, `mod operator`
├── renovate.json  .sops.yaml  .gitignore
├── .github/workflows/                  one path-filtered workflow per project
├── docs/
│   ├── contracts.md                    interfaces between projects (metrics, labels, APIs)
│   └── releasing.md                    versioning and tag scheme
├── infra/                              everything that is in this repo today, minus hardware
│   ├── README.md  Justfile  CLAUDE.md  docs/
│   └── inventory/  nixos/  linux/  appliance/  shared/  dotfiles/  artifacts/
└── apps/
    ├── herald/                         Go: per-host exporter, rarely changes
    ├── watchman/                       Java: API and authorization behind operator (after the restructure)
    └── operator/                       Rust: Leptos UI + thin Axum server
```

## Decisions

- **All repositories are public,** except archived ones, which may be made private.
- **Semantic versioning, per app.**
  - Git tags are `<app>/vX.Y.Z` (e.g. `watchman/v1.2.0`). Images are tagged `X.Y.Z`, `X.Y`, `X` and `latest`.
  - Every app starts at `1.0.0`.
  - Major means a breaking change to what consumers rely on: watchman's API or config, operator's deployment env or auth flow, a renamed or removed metric.
  - `infra/` isn't versioned; a deploy is a commit. (`hardware/` wasn't either, before it moved to `3d-printing`.)
- **App history isn't carried over.** Each app comes in as a fresh copy, and its old repository is archived with a README pointing here.
- **App personas (final):** each app is named for a person in its role. **herald** runs on each host and announces that host's state, **watchman** watches and gathers, and **operator** is where you act.
- **Image names:** `allanelewis/homelab-watchman` stays. `allanelewis/homelab-herald` and `allanelewis/homelab-operator` are new; `allanelewis/homelab-metrics` and `allanelewis/homelab-dashboard` are retired.
- **Renovate tracks every dependency,** in `infra/`, `apps/` and `.github/`. That includes immich, authentik and node_exporter, through regex managers. Renovate already handles Go, Gradle and Cargo, so rebuilding it isn't a good use of time.
- **Watchman becomes the Java API and authorization backend for operator.**
  - It gathers operations data (Prometheus, Alertmanager, Gatus, open Renovate PRs) and owns the operator↔watchman contract. Operator is left with the UI.
  - It keeps its name and the `allanelewis/homelab-watchman` image, but is rebuilt from scratch after the restructure. The old code isn't imported, because almost all of it is the dependency pipeline Renovate replaces.

## Working Conventions

- **Branches:** `restructure/<phase>/<goal>`, e.g. `restructure/0/move-infra`.
  - `<goal>` is kebab-case, starts with a verb, and says what the branch achieves.
  - The same scheme applies in the old app repos.
  - One branch per PR, deleted after merge. Never create a bare `restructure/<phase>` branch, because git then refuses every branch underneath it.
- **PR titles:** `Restructure <phase>: <what it does>`.
- **Switches:** bellatrix and deneb can be switched as needed; every other host needs explicit approval. Rollouts that are ready but waiting for a good time go in Phase 4.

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
- [x] Release from here — `restructure/1/release-herald`
  - [x] Add `.github/workflows/herald.yml`: check and build on changes to `apps/herald/**`, publish `allanelewis/homelab-herald` on `herald/v*` tags.
  - [x] Add shared Docker Hub credentials (`DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`) to Doppler and to this repository's secrets, for every app to use.
  - [x] Fill in `docs/releasing.md` with the real flow.
  - [x] After merge: tag `herald/v1.0.0` and check the published image. `1.0.0`, `1.0`, `1` and `latest` all point to `sha256:f81a9e42…`; it runs non-root and reports version 1.0.0.
- [x] Deploy it — `restructure/1/deploy-herald`
  - [x] Rename the NixOS container module (`oci-containers/homelab-metrics` → `homelab-herald`) and the Ansible compose template to match, pinning `homelab-herald:1.0.0` by digest by hand (the bots won't follow a new image name). Keep the metric names (`homelab_public_ip_*`, `nixos_system_*`) and the Prometheus scrape job and labels unchanged.
  - [x] Have the Ansible role stop and remove the old `homelab-metrics` Compose project, or the new container can't bind port 9102.
  - [x] After merge: switch bellatrix and deneb, and converge altair and vega. The other NixOS hosts move in Phase 4.
- [x] Retire `homelab-metrics` — `restructure/1/retire-homelab-metrics`
  - [x] Give the old repository a README pointing at `apps/herald/` (`restructure/1/point-to-herald` there).
  - [x] Remove it from bellatrix's `devCheckouts`. In the homepage bookmarks, replace it with herald and add watchman (the bookmark change reaches pollux with its Phase 4 switch). Fix docs that still describe the old image.
  - [x] Archive the GitHub repository and make it private. Leave its images on Docker Hub.
- [x] Verify on the hosts switched so far:
  - [x] bellatrix, deneb, altair and vega run `homelab-herald:1.0.0` by digest (`sha256:f81a9e42…`), with the old container and Compose project gone.
  - [x] Prometheus still scrapes `homelab_public_ip_*` and `nixos_system_*` from every target, and records `herald_build_info` for bellatrix. Deneb, altair and vega are sandboxes and aren't scraped, by design.
  - [x] A change that only touches `infra/` doesn't trigger the herald workflow: merging #751 ran no herald job.

### Phase 2 — Hand dependency tracking to Renovate, and retire the old watchman

- [x] Decide watchman's future: Renovate takes over all dependency tracking, and watchman is rebuilt later as operator's API and authorization backend (see Decisions) — `restructure/2/decide-watchman-future`
- [x] Track what only watchman covers today with Renovate — `restructure/2/track-everything-with-renovate`
  - All three pins are plain version strings: the immich and authentik Compose files are fetched with curl when the service starts, so there's no Nix hash to update.
  - [x] **immich:** a regex manager on `immichVersion` in `infra/nixos/profiles/immich/default.nix`, using the `github-releases` datasource for `immich-app/immich`.
  - [x] **authentik:** a regex manager on `authentikVersion` in `infra/nixos/profiles/authentik/default.nix`, using the `docker` datasource for `ghcr.io/goauthentik/server`.
  - [x] **node_exporter:** a regex manager on `node_exporter_version` in the `linux_services` role's defaults, using `github-releases` for `prometheus/node_exporter`, with the `v` prefix stripped.
  - [x] **Terraform providers:** Renovate's built-in Terraform manager already tracks the `bpg/proxmox`, `hashicorp/local` and Terraform floors in `host_provisioning`.
  - [x] Wind authentik back to `2026.11.0` and node_exporter to `1.13.0`, one patch each, so Renovate has a bump to find. A local Renovate dry run proposes immich `v4.0.1`, authentik `2026.11.1` and node_exporter `1.13.1`. Closed watchman's immich PR (#712).
  - [x] After merge: Renovate opened all three PRs; the authentik and node_exporter bumps are merged, and immich v4 (#758) moves to Phase 4. The dependency dashboard lists 29 dependencies under `infra/`: everything watchman scanned (28), plus Terraform's own version.
- [x] Remove the old watchman from this repository — `restructure/2/remove-watchman`
  - [x] Delete its NixOS container module and profile, including the `homelab-watchman.yaml` sops file.
  - [x] Delete castor's `homelab-watchman` scrape job and the `HomelabWatchman*` alerts. Castor picks this up with its Phase 4 switch.
  - [x] Remove it from bellatrix's `devCheckouts` and from the homepage bookmarks.
  - [x] Docs:
    - Drop watchman's scan targets and scan root from `docs/contracts.md`, and the reference to them in the root `CLAUDE.md`.
    - Make `docs/releasing.md` and `infra/docs/operations.md` say that only Renovate opens bump PRs.
  - [x] After merge:
    - delete every `HOMELAB_WATCHMAN_*` secret from Doppler;
    - revoke watchman's GitHub token and AI API key;
    - switch bellatrix and remove its `homelab-watchman` checkout.
- [x] Archive `homelab-watchman`. Leave its images on Docker Hub.
- [x] Verify:
  - `infra/` has no watchman references left, and Doppler has no `HOMELAB_WATCHMAN_*` secrets;
  - Renovate's dashboard covers every dependency under `infra/`, `apps/` and `.github/`;
  - the immich, authentik and node_exporter bumps came from Renovate (#758, #757, #756).

### Phase 3 — `homelab-dashboard` → `apps/operator/`

- [x] Import and rename — `restructure/3/import-operator`
  - [x] Copy into `apps/operator/`. Rename the crate (and its wasm binary) to `homelab-operator`; the `server` binary keeps its name.
  - [x] Add a `Justfile` and `mod operator` at the root. Carry over `CLAUDE.md`, fixing its outdated CI notes, and check that `Cargo.lock` is tracked.
  - [x] Rename the NixOS profile, container module, container and sops env file to `homelab-operator`. Keep the hostname, the Authentik redirect URIs and the `HOMELAB_DASHBOARD_*` env var names for now. The image ref stays on the last `homelab-dashboard` release until the first `homelab-operator` one. Pollux picks up the rename with its Phase 4 switch.
  - [x] Review the code:
    - run `cargo fmt`, and fix clippy;
    - add the first tests: PromQL escaping, helpers, and which routes need a login;
    - give the session a new ID on login (session fixation);
    - return errors instead of panicking in `login`, `logout` and `/api/me`;
    - add a `.dockerignore`, and a README covering purpose, configuration, local runs and deployment.
- [x] Release from here — `restructure/3/release-operator`
  - [x] Add `.github/workflows/operator.yml`:
    - checks: `cargo fmt --check`, clippy on both binaries, `cargo test --bin server` and `docker build`;
    - publish on `operator/v*` tags, refusing a tag that doesn't match `Cargo.toml`'s version;
    - push with the shared `DOCKERHUB_*` secrets.
  - [x] Build the image with a pinned, checksum-verified prebuilt `trunk` instead of compiling it (builds take 1:15 instead of 5:20), and run it non-root on `distroless/cc-debian12`.
  - [x] Fill in operator in `docs/releasing.md`.
  - [x] After merge: tag `operator/v1.0.0`, check the published image, and set the new image ref in Nix by hand (`restructure/3/pin-operator-image`). `1.0.0`, `1.0`, `1` and `latest` all point to `sha256:30369d3f…`; it runs non-root, and a smoke test against the real Prometheus passes. Pollux switches in Phase 4.
- [x] Retire `homelab-dashboard`
  - [x] Give the old repository a README pointing at `apps/operator/` (pushed straight to its `main`).
  - [x] Remove it from bellatrix's `devCheckouts`. In the homepage bookmarks, replace it with operator (the bookmark change reaches pollux with its Phase 4 switch).
  - [x] Archive the GitHub repository. Its Docker Hub secrets were GitHub repository secrets, so they go with it. Leave its images on Docker Hub.

### Phase 4 — Fleet Migration

Rollouts that are ready, or will be once their phase lands, but are waiting for a good time. Nothing here blocks the other phases. Every host here needs explicit approval to switch, and one pollux switch can cover all of its items.

- [x] Switch the remaining NixOS hosts to herald: pollux, castor, capella, regulus and antares. Castor's switch also drops watchman's scrape job and alerts (Phase 2), and pollux's picks up the bookmark changes.
  - [x] Each one runs `homelab-herald:1.0.0` by digest (`sha256:f81a9e42…`), the old `homelab-metrics` unit is gone, and Prometheus shows `herald_build_info` 1.0.0 for all six scrape targets. Each host missed one or two scrapes (15–30 s) while its container was swapped, and none since.
  - [x] Castor no longer has the `homelab-watchman` scrape job or the `HomelabWatchman*` rules. Its switch also applied Renovate's authentik `2026.11.1` bump; Gatus saw authentik down for about a minute during the restart.
  - [x] Pollux's homepage bookmarks list Operator and Herald, and no longer Homelab Dashboard or Homelab Watchman.
  - [x] Capella's switch left Frigate running: same image digest and unchanged unit.
- [x] Switch pollux to `homelab-operator:1.0.0` once Phase 3 has set the image ref.
  - [x] Pollux runs `homelab-operator:1.0.0` by digest (`sha256:30369d3f…`) as non-root, in place of the old `dashboard` container, with its env from `homelab_operator_env`.
  - [x] `allanshomelab.com` serves the new frontend, `/api/hosts` needs a login, `/auth/login` redirects to Authentik, and Gatus's check stayed up through the switch.
  - [x] Log in and out once on `allanshomelab.com`, to confirm the full Authentik round trip.
- [x] Remove the unused OpenVPN gateway: `profiles/openvpn-gateway/` (with its `client.conf` and sops file `openvpn.yaml`), and the `openvpn-client` and `vpn-kill-switch` modules. Nothing had imported the profile since capella dropped it when the VPN moved to UniFi (`8d7bfa1a`), so no host's system changes. The VPN account is still used on UniFi.
- [x] Rebuild or converge the three sandbox hosts (deneb, altair, vega), so each one starts again from current images and configuration.
  - [x] **deneb (NixOS VM):** rebuild the NixOS VM template from its updated lock (released 26.11, `a70507a`) with `just infra nixos-vm-template`, then re-provision deneb from it.
  - [x] **altair (Ubuntu) and vega (Arch):** rebuild them from their templates if needed, then converge with `just infra linux-converge "" "altair,vega"`.

### Phase 5 — Clean up

- [x] Delete the old calendar-versioned tags for `homelab-watchman` from Docker Hub, so the rebuilt watchman's `1.0.0` never competes with them — `restructure/5/drop-version-guards`
- [x] Remove the version-scheme rules from Renovate.
- [x] Extract `hardware/` into its own 3D printing repository, and remove `mod hardware` from the root `Justfile` — `restructure/5/extract-hardware`
  - [x] [`allan-lewis/3d-printing`](https://github.com/allan-lewis/3d-printing) has the parts under `rack-hardware/` with their history, plus an empty `gridfinity/`. All 23 models still render.
  - [x] Add it to `devCheckouts` and the homepage bookmarks.
- [ ] Replace this README with a permanent one for the monorepo, and make sure `docs/releasing.md` and `docs/contracts.md` are current.

## After the Restructure

These are separate efforts, listed here only for direction:

- [ ] **Upgrade immich to v4** (Renovate's #758). Moved from Fleet Migration.
  - [ ] Read the v4 release notes for breaking changes, and diff the upstream `docker-compose.yml` between v3.4.3 and v4.0.1, since the module fetches it for whatever version is pinned.
  - [ ] Merge #758, switch antares, and check that the web UI, the machine-learning container and the database come up, and that existing photos load.
- [x] **Leftover check from Phase 3:** Renovate opens a bump PR for operator's next release. It opened #779 for `homelab-operator` 1.0.1 (`sha256:558183ca…`), which pollux now runs.

- Build the new watchman in `apps/watchman/`:
  - Start with a Spring Boot skeleton, a `Justfile` and `mod watchman`.
  - Add a `watchman/v*` release workflow that publishes `allanelewis/homelab-watchman` with the shared `DOCKERHUB_*` secrets.
  - Move its first endpoint over from operator's Axum server, and release it as `1.0.0`.
- Move the rest of the data gathering (Prometheus, Alertmanager, Gatus) out of operator's Axum server into watchman, one endpoint at a time.
- Make watchman's generated `apps/watchman/openapi.json` the operator↔watchman contract, checked in CI on both sides.
- Move security into watchman. Operator keeps handling sessions at first, then forwards the Authentik token so watchman authorizes every call.
- Add operations views (open Renovate PRs, per-host state), then actions, ending with NixOS `test`/`switch` triggered from operator.
- Revisit auto-deploy, and consider building the apps with Nix from this repository instead of going through Docker Hub.
