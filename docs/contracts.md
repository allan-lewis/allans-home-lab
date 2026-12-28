# Contracts Between Projects

These are the interfaces one project in this repository relies on from another. Changing one side means checking every consumer listed here, in the same PR where possible. Breaking a contract an app produces is a major version bump for that app (see [releasing](releasing.md)).

```mermaid
flowchart LR
  herald -- "exporter metrics" --> prom[(Prometheus)]
  infra["infra: Gatus, recording rules, task-wrapper"] -- "labels and metrics" --> prom
  prom -- "PromQL" --> watchman
  watchman -- "openapi.json" --> operator
  authentik[(Authentik)] -- "OIDC tokens" --> operator
  authentik -- "OIDC tokens" --> watchman
```

## operator ↔ watchman API

- **Producer:** watchman (`apps/watchman/`).
- **Consumer:** operator's server and frontend.
- **Contract:** `apps/watchman/openapi.json`, generated from watchman's code.
  - Every endpoint lives under `/api`.
  - Endpoints under `/api/public/` take no token, and every other endpoint requires one, with no exceptions. Health and info are public, at `/api/public/health` and `/api/public/info`.
  - watchman's CI fails if the checked-in file differs from what the code generates.
  - operator's CI checks its client against the file, so a change that breaks operator fails before it merges.
- **Compatibility:**
  - Adding an endpoint, or an optional field, is a minor release.
  - Removing or renaming one, changing a type, or making a field required is a major release.
  - Release and deploy watchman before the operator that depends on it.

## Authentication tokens

- **Producer:** Authentik on castor, through the OIDC application used by operator.
- **Consumers:** operator (login and session) and watchman (authorization).
- **Contract:**
  - operator sends the signed-in user's Authentik access token on every non-public call, as `Authorization: Bearer <token>`.
  - watchman verifies the token's signature against the issuer's published keys, and checks its issuer, audience and expiry.
  - watchman authorizes the call by the user's Authentik groups.
  - Public endpoints take no token.
- **Changing it:** changing the issuer, the client, or the groups watchman checks needs Authentik, operator's env and watchman's config updated together.

## Gatus SLO labels

- **Producer:** Gatus on castor (`infra/nixos/hosts/castor/gatus.nix`). deneb runs its own Gatus for testing.
- **Consumer:** watchman, which serves operator's public status page and SLOs page.
- **Contract:** an endpoint meant for the public SLO display carries an `extra-labels` block. Those labels surface as Prometheus labels on the `gatus_results_*` metrics.

| Label | Required | Meaning |
|---|---|---|
| `slo_public` | yes | `"true"` puts the check on the public status page. |
| `slo_name` | no | Display name; falls back to the Gatus `name` label. |
| `slo_desc` | no | Subheading shown under the name. |
| `slo_url` | no | Link shown as-is, so it must include the scheme (`https://...`). |

watchman discovers the public set by querying `gatus_results_endpoint_success{slo_public="true"}`. No app's code keeps a list of checks.

## SLO recording rules

- **Producer:** `infra/nixos/profiles/prometheus-stack/slo-rules.yaml`.
- **Consumer:** watchman, for the headline SLO percentage and the live "Unstable" state.
- **Contract:** `homelab_slo_1h`, `homelab_slo_7d` and `homelab_slo_28d`, each a 0–1 success ratio per Gatus check. They don't carry the `slo_*` labels, so consumers must look up the public set from the raw Gatus metric first.

## Task metrics

- **Producer:** the `task-wrapper` module (`infra/nixos/modules/homelab-modules/task-wrapper/`). It writes textfile-collector metrics for every wrapped systemd task.
- **Consumers:**
  - watchman, for operator's tasks page;
  - the `HomelabTask*` alerts in `infra/nixos/profiles/prometheus-stack/rules.yaml`.
- **Contract:**
  - The metrics are `homelab_task_last_success_unix`, `homelab_task_last_run_unix` and `homelab_task_last_exit_code`, labelled by `task`.
  - The `homelab_task_allowed_age_seconds` recording rule sets each task's maximum allowed age.

## herald exporter

- **Producer:** herald (`apps/herald/`), on every host, scraped on port 9102 under the `homelab-metrics` job.
- **Consumers:**
  - the `HomelabPublicIP*` and `NixOSCurrentGenerationNotBooted` alerts;
  - watchman, for operator's public IP and NixOS generation views.
- **Contract:**
  - **Public IP:** `homelab_public_ip_numeric` and `homelab_public_ip_last_success_unix`.
  - **NixOS generations:**
    - `nixos_system_generation_count`
    - `nixos_system_generation_current`
    - `nixos_system_generation_current_timestamp_seconds`
    - `nixos_system_last_switch_timestamp_seconds`
    - `nixos_system_booted_is_current`
    - `nixos_system_info`, with the labels `current_system`, `booted_system`, `current_generation`, `booted_generation`, `current_version`, `booted_version` and `booted_is_current`.
  - herald's own health metrics (`herald_build_info`, `herald_nixos_collect_success`) aren't part of the contract.

## Renovate and GitHub

- **Producer:** Renovate's PRs on this repository, read through the GitHub API.
- **Consumer:** watchman, for operator's open-PRs view.
- **Contract:** Renovate's PRs are the ones whose branches start with `renovate/`. Changing the branch prefix in `renovate.json` means updating watchman's GitHub query.
