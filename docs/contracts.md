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
- **Contract:** one file, `apps/watchman/openapi.json` (OpenAPI 3.1). springdoc generates it from watchman's controllers and response records, and watchman serves the same document at `/api/public/openapi.json`.
  - Every endpoint lives under `/api`.
  - Endpoints under `/api/public/` take no token, and every other endpoint requires one, with no exceptions. The document marks them with an `authentik` bearer requirement. Health and info are public, at `/api/public/health` and `/api/public/info`, but aren't in the document.
  - Every response field is always present (`required`). A field watchman may send as `null` says so in its type, e.g. `["number", "null"]`. That comes from JSpecify's `@Nullable` on the record component.
- **Two checks, one file:**
  - **watchman's CI** (`OpenApiContractTests`) fails if the checked-in file differs from what the code serves. `just watchman openapi` regenerates it, and the regenerated file is committed with the change.
  - **operator's CI** (`src/server/contract.rs`) reads the same file. It checks that every route operator forwards exists, with the token requirement operator expects. It then builds sample responses from the schemas, with nullable fields as `null` and then with values, plus every enum value, and parses them with the frontend's own models. operator's workflow also runs when `apps/watchman/openapi.json` changes, so a watchman change that breaks operator fails in the PR that makes it.
- **Compatibility:**
  - Adding an endpoint, or a field, is a minor release: operator ignores fields it doesn't know.
  - Making a nullable field never `null` is a minor release too.
  - Removing or renaming an endpoint or a field, changing a type, or letting a field be `null` is a major release.
  - Release and deploy watchman before the operator that depends on it.

## Authentication tokens

- **Producer:** Authentik on castor, through the OIDC application used by operator.
- **Consumers:** operator (login and session) and watchman (authorization).
- **Contract:**
  - operator requests the `openid profile email offline_access` scopes at login, and keeps the access and refresh tokens in its server-side session. They never reach the browser.
  - It sends the access token on every non-public call to watchman, as `Authorization: Bearer <token>`, refreshing it first when it's close to expiring. A failed refresh means the user is logged out.
  - The token is an Authentik access token: an RS256 JWT, from operator's application.
  - watchman checks its signature against the issuer's JWKS, and also checks:
    - the issuer, which must exactly equal `WATCHMAN_AUTH_ISSUER_URI`;
    - the audience, which must include one of `WATCHMAN_AUTH_AUDIENCES` (operator's client ID);
    - expiry and not-before.
  - Every call outside `/api/public/` also needs `WATCHMAN_AUTH_REQUIRED_GROUP` (default `homelab-operators`) in the token's `groups` claim.
  - watchman answers `401` for a missing or invalid token and `403` without the group. It keeps no session and sets no cookies.
  - Public endpoints take no token.
- **Environments:** dev (bellatrix) and prod (pollux) use separate Authentik applications, so each watchman accepts only its own environment's tokens. Both share the `homelab-operators` group.
- **Changing it:** changing the issuer, the client, the scopes or the group means updating Authentik, operator's env and watchman's config together.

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
- **Evaluation:** every 5 minutes. Read them with `last_over_time(<rule>[10m])`, never on their own. An instant query can miss them for a moment during each run. watchman's queries use a 1-minute lookback, under which they'd be missing altogether.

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
  - `nixos_system_info`'s state is in its labels, so a reboot or switch starts a new series. Consumers must expect two series for a host, briefly, and keep the newest (`timestamp()`).

## Renovate and GitHub

- **Producer:** Renovate's PRs on this repository, read through the GitHub API.
- **Consumer:** watchman, for operator's open-PRs view.
- **Contract:** Renovate's PRs are the ones whose branches start with `renovate/`. Changing the branch prefix in `renovate.json` means updating watchman's GitHub query.
