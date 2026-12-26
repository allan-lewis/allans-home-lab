# herald

herald runs on every homelab host and announces that host's state as Prometheus metrics. It's the small, stable member of the three homelab apps:
- **herald** announces each host's state.
- **watchman** watches and gathers.
- **operator** is where you act.

It was called `homelab-metrics` until the move into this repository. The metric names didn't change.

## What it reports

| Metric | Labels | Meaning |
|---|---|---|
| `homelab_public_ip_numeric` | `public_ip` | The host's public IPv4 address. The value is the address as a number (big-endian), and the label is the dotted form. Refreshed every 2 minutes. |
| `homelab_public_ip_last_success_unix` | | When the address was last refreshed successfully. A failed lookup leaves it alone. |
| `nixos_system_generation_count` | | Number of NixOS system generations on the host. |
| `nixos_system_generation_current` | | The active generation, or `0` if the active system isn't a generation at all (during `nixos-rebuild test`). |
| `nixos_system_generation_current_timestamp_seconds` | | When the active generation was created (`0` when it isn't a generation). |
| `nixos_system_last_switch_timestamp_seconds` | | When the system profile last changed. |
| `nixos_system_booted_is_current` | | `1` if the host is running the system it booted, `0` if a switch is waiting for a reboot. |
| `nixos_system_info` | `current_system`, `booted_system`, `current_generation`, `booted_generation`, `current_version`, `booted_version`, `booted_is_current` | Always `1`; the details are in the labels. |
| `herald_nixos_collect_success` | | `1` if the last NixOS reading worked. `0` means it failed, and the `nixos_system_*` metrics are absent. |
| `herald_build_info` | `version`, `goversion` | Always `1`; which herald is running. |

It also serves the standard Go runtime (`go_*`), process (`process_*`) and scrape (`promhttp_*`) metrics.

The `nixos_system_*` metrics only appear when `ENABLE_NIXOS_METRICS` is on.

### Why these exist

- **Public IP.** Every host reports its public address, and they normally agree. The exception is regulus, which routes through a VPN. The `HomelabPublicIPPatternInvalid` alert expects exactly two distinct addresses across the fleet, so it catches both a dropped VPN and an unexpected route change.
  - `HomelabPublicIPMetricStale` fires if a host's address hasn't refreshed for 20 minutes.
  - The dashboard shows the addresses.
- **NixOS generations.** `NixOSCurrentGenerationNotBooted` uses `nixos_system_booted_is_current` to flag hosts waiting for a reboot. The dashboard's generations view reads `nixos_system_info`.

**These names and labels are a contract** ([docs/contracts.md](../../docs/contracts.md)). Renaming or removing one breaks alerts or the dashboard, and is a major version bump.

## Endpoints

| Path | Response |
|---|---|
| `GET /metrics` | The metrics above, in Prometheus text format. |
| `GET /healthz` | `{"status":"ok"}` while the process is serving. Collection problems show up in the metrics, not here. |
| anything else | `404` (in proxy mode, everything except `/healthz` is forwarded; see below). |

## Configuration

herald is configured entirely by environment variables. Malformed values stop it at startup with an error that names the variable.

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `9102` | Port to listen on. Prometheus scrapes 9102 on every host. |
| `ENABLE_NIXOS_METRICS` | off | `true`/`yes`/`on`/`1` turns on the NixOS collector. Only use it on NixOS hosts, with `/nix/var/nix/profiles` and `/run` mounted read-only at the same paths. |
| `FORWARD_METRICS_URL` | unset | Proxy mode: forward every request except `/healthz` to this URL's `/metrics`, and collect nothing locally. Can't be combined with `ENABLE_NIXOS_METRICS`. |
| `PUBLIC_IP_URL` | `https://icanhazip.com` | Plain-text service that returns the caller's public IP. Override it for local testing. |

The command itself takes no arguments except `--version`.

### Proxy mode

Proxy mode lets a host whose exporter can't listen on 9102 still be scraped there: herald listens on 9102 and relays to the other exporter. Upstream failures return `502`.

No host uses it today. The Ansible template still supports it (`homelab_metrics_forward_url`), so it's kept.

## Build and run locally

You need Go 1.26 or newer (on bellatrix it comes from the `devops` NixOS profile), and Docker for the image. Run recipes from this folder (`just <recipe>`), or from the repository root (`just herald <recipe>`).

```bash
just test                # unit tests, with the race detector
just check               # gofmt + go vet
just run                 # serve on the dev port, 9203
just run true            # ...with NixOS metrics (on a NixOS host)
just dev                 # live reload on 9203 (needs `air`)
just build 1.2.3         # ./herald, reporting version 1.2.3
just image 1.2.3         # container image homelab-herald:1.2.3
```

The dev port is 9203, so a local run doesn't collide with the deployed herald on 9102. Bellatrix's firewall already allows 9203.

Then:

```bash
curl -s localhost:9203/metrics | grep -E '^(homelab|nixos|herald)_'
curl -s localhost:9203/healthz
```

To try the image the way NixOS deploys it:

```bash
just image dev
docker run --rm --network=host -e PORT=9203 -e ENABLE_NIXOS_METRICS=true \
  -v /nix/var/nix/profiles:/nix/var/nix/profiles:ro -v /run:/run:ro \
  homelab-herald:dev
```

The image is distroless and runs as a non-root user. Reading the generation symlinks needs no extra permissions.

## Deployment

- **NixOS hosts:** every host runs it, through the `oci-containers` module imported by the `base` module (`infra/nixos/modules/oci-containers/`). It runs on the host network with the NixOS metrics on.
- **Legacy Ansible hosts:** the `linux_services` role runs it with Docker Compose (`infra/linux/ansible/roles/linux_services/`).
- **Prometheus:** castor scrapes every host on 9102, under the `homelab-metrics` job. The job name stays as it is, so dashboards and alerts are unaffected by the rename.

Until the first `herald/v1.0.0` release, hosts keep running the old `allanelewis/homelab-metrics` image. Releasing is covered in [docs/releasing.md](../../docs/releasing.md).

## Code layout

| Path | What's there |
|---|---|
| `main.go` | Wiring: config, the metrics registry, the HTTP server and graceful shutdown. |
| `internal/config` | Environment variable parsing and validation. |
| `internal/publicip` | The public IP lookup and its two metrics. |
| `internal/nixos` | The NixOS generation reader (`Read`) and its Prometheus collector. |
| `internal/proxy` | Proxy mode. |
| `internal/server` | HTTP routes. |
