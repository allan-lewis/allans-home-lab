# Contracts Between Projects

These are the interfaces one project in this repository relies on from another. Changing one side means checking every consumer listed here, in the same PR where possible.

## Gatus SLO labels

- **Producer:** Gatus on castor and deneb (`infra/nixos/hosts/<host>/gatus.nix`).
- **Consumers:** the dashboard (later operator) public status page and its SLOs page.
- **Contract:** an endpoint meant for the public SLO display carries an `extra-labels` block. Those labels surface as Prometheus labels on the `gatus_results_*` metrics.

| Label | Required | Meaning |
|---|---|---|
| `slo_public` | yes | `"true"` puts the check on the public status page. |
| `slo_name` | no | Display name; falls back to the Gatus `name` label. |
| `slo_desc` | no | Subheading shown under the name. |
| `slo_url` | no | Link shown as-is, so it must include the scheme (`https://...`). |

The dashboard discovers the public set by querying `gatus_results_endpoint_success{slo_public="true"}`. There's no list in the dashboard's code.

## SLO recording rules

- **Producer:** `infra/nixos/profiles/prometheus-stack/slo-rules.yaml`.
- **Consumers:** the dashboard's headline SLO percentage and its live "Unstable" state.
- **Contract:** `homelab_slo_1h`, `homelab_slo_7d` and `homelab_slo_28d`, each a 0–1 success ratio per Gatus check. They don't carry the `slo_*` labels, so consumers must look up the public set from the raw Gatus metric first.

## Task metrics

- **Producer:** the `task-wrapper` module (`infra/nixos/modules/homelab-modules/task-wrapper/`), which writes textfile-collector metrics for every wrapped systemd task.
- **Consumers:** the dashboard's tasks page, and the `HomelabTask*` alerts in `infra/nixos/profiles/prometheus-stack/rules.yaml`.
- **Contract:** `homelab_task_last_success_unix`, `homelab_task_last_run_unix` and `homelab_task_last_exit_code`, labelled by `task`. The `homelab_task_allowed_age_seconds` recording rule sets each task's maximum allowed age.

## herald exporter

- **Producer:** herald (`apps/herald/`), formerly `homelab-metrics`. The metric names didn't change in the rename, so a host still on the old `allanelewis/homelab-metrics` image exports the same contract.
- **Consumers:**
  - the `HomelabPublicIP*` and `NixOSCurrentGenerationNotBooted` alerts;
  - the dashboard's public IP and NixOS generation views.
- **Contract:**
  - **Public IP:** `homelab_public_ip_numeric` and `homelab_public_ip_last_success_unix`.
  - **NixOS generations:** `nixos_system_generation_count`, `nixos_system_generation_current`, `nixos_system_generation_current_timestamp_seconds`, `nixos_system_last_switch_timestamp_seconds`, `nixos_system_booted_is_current` and `nixos_system_info`.
  - `nixos_system_info`'s labels: `current_system`, `booted_system`, `current_generation`, `booted_generation`, `current_version`, `booted_version`, `booted_is_current`.
  - Renaming or removing any of these, or one of those labels, is a major version bump.
  - herald's own health metrics (`herald_build_info`, `herald_nixos_collect_success`) aren't consumed by anything yet.

## watchman

- **Producer:** `homelab-watchman` (moving to `apps/watchman/` in Phase 2).
- **Consumers:**
  - **Scan targets** in this repository, with fixed paths relative to the scan root:
    - `nixos/profiles/immich/default.nix` (`immichVersion`);
    - `nixos/profiles/authentik/default.nix` (`authentikVersion`);
    - `linux/ansible/roles/linux_services/defaults/main.yaml` (`node_exporter_version`);
    - `image = "..."` refs in any `.nix` file;
    - compose-style `image:` refs under `linux/`;
    - `required_providers` version floors in any `.tf` file.
  - **Metrics:** the `HomelabWatchman*` alerts read its `/api/metrics`.
- **Scan root:** `HOMELAB_WATCHMAN_SCAN_ROOT=infra`, set in Doppler for local runs on bellatrix and in the container module (`infra/nixos/modules/oci-containers/homelab-watchman/`) for a deployment. Both need to change together until Phase 2 makes `infra` the default.

## operator ↔ watchman API

Not defined yet. Once the dashboard's data gathering moves into watchman, watchman's generated `apps/watchman/openapi.json` becomes this contract and both sides check it in CI.
