# Architecture

How the homelab is put together: the hosts, what runs where, and how data, logins and deploys flow between the projects in this repository.

## The fleet

Every host is defined once, in a TOML file under [`infra/inventory/hosts/`](../infra/inventory/hosts/). Terraform, Ansible and NixOS all read their inputs from that inventory, so no tool owns a host's definition.

| Host | Kind | Role | Runs |
|---|---|---|---|
| castor | NixOS, bare metal | applications | Traefik, Cloudflare Tunnel, Authentik, Prometheus + Alertmanager + Grafana, Gatus, Vaultwarden, Twingate, S3 mirror |
| pollux | NixOS, bare metal | applications | operator, watchman, Homepage, Checkmk, Trilium, Twingate |
| antares | NixOS, Proxmox VM | media | Immich, Plex, Jellyfin, Tautulli |
| regulus | NixOS, bare metal | media | Media acquisition stack, with egress through a VPN |
| capella | NixOS, bare metal | applications | Frigate (NVR) |
| bellatrix | NixOS, bare metal | devops | The development desktop: checkouts of every repository, and the toolchains |
| polaris | Appliance, Proxmox VM | NAS | TrueNAS: media library, and the target for host backups |
| deneb | NixOS, Proxmox VM | sandbox | A small Prometheus + Gatus stack for trying changes |
| altair, vega | Ubuntu and Arch, Proxmox VMs | sandbox | Kept for Ansible and compatibility testing |

Home Assistant runs as an appliance VM alongside TrueNAS. The sandbox hosts are deliberately left out of production monitoring.

Every NixOS host runs herald, whose metrics castor's Prometheus scrapes.

## The apps

The three apps split cleanly by job. Each owns one concern and talks to the others only through a written [contract](contracts.md).

```mermaid
flowchart LR
  subgraph hosts["every host"]
    herald
  end
  subgraph castor
    prom[(Prometheus)]
    am[(Alertmanager)]
    gatus[(Gatus)]
    authentik[(Authentik)]
    traefik{{Traefik}}
  end
  subgraph pollux
    watchman
    operator
  end
  herald -- ":9102/metrics" --> prom
  gatus -- "gatus_results_*" --> prom
  prom -- PromQL --> watchman
  am -- alerts --> watchman
  github[(GitHub API)] -- "Renovate PRs" --> watchman
  operator -- "REST + bearer token" --> watchman
  operator <-->|OIDC| authentik
  watchman -. "verifies tokens" .-> authentik
  browser((browser)) --> traefik --> operator
```

### herald: announce

herald is a small Go exporter on every host. It reports what only the host itself can see: its public IP address and its NixOS generation state. It holds no state and has no dependencies, and it rarely changes.

### watchman: watch and gather

watchman is a Spring Boot service, and the only app that talks to the homelab's data sources:

- **Prometheus:** SLOs, host and scrape-target health, certificates, scheduled tasks, NixOS generations.
- **Alertmanager:** the alerts that are firing.
- **Gatus,** through Prometheus: live endpoint health and the public status page's checks.
- **GitHub:** open Renovate PRs, and per-host deploy state.

It polls each source in the background and answers from in-memory caches, so a page load never fans out into a burst of queries. It also owns authorization. It's a stateless API, with no sessions, cookies or login routes. Every call except the public status endpoints has to carry a valid Authentik access token for operator's application, and the caller must be in the `homelab-operators` group. watchman decides what that caller may read or do. Operations actions, up to and including a NixOS `test` or `switch`, are requests to watchman, which checks them before running anything.

Its API is described by a generated `apps/watchman/openapi.json`. That file is the operator↔watchman contract, and both apps check it in CI.

### operator: act

operator is the web front end, a Leptos app compiled to WASM and served by a thin Axum server.

- **Public:** a status page at [allanshomelab.com](https://allanshomelab.com), with a 28-day SLO and live health for each public check.
- **Private, after an Authentik login:**
  - Overview, SLOs, hosts, scrape targets, certificates, alerts, tasks and generations.
  - Open Renovate PRs, and per-host state.
  - Actions.

operator keeps no data of its own. Its server handles the OIDC login and the session. It keeps the user's Authentik access and refresh tokens server-side, refreshes them as needed, and forwards the access token on every call to watchman.

## Requests and logins

1. A browser reaches `allanshomelab.com` through Cloudflare Tunnel, which runs on castor. Traefik on castor routes it to operator on pollux.
2. Public pages call watchman's public endpoints through operator, with no token.
3. **Signing in:**
   - operator redirects to Authentik and completes the OIDC code flow;
   - it keeps the session server-side;
   - from then on it sends the user's access token to watchman as a bearer token.
4. watchman verifies the token against Authentik's signing keys (issuer, audience, expiry), and checks the caller is in `homelab-operators` before it answers or acts.

The token is the only identity watchman trusts. operator decides nothing about access, so a bug in the UI can't widen it.

## Deploys

```
change merged ─► <app>/vX.Y.Z tag ─► CI publishes image ─► Renovate bump PR in infra/ ─► merge ─► nixos-switch <host>
```

- **Apps** are released by tag and deployed by pinning `X.Y.Z@sha256:…` in `infra/`. See [releasing](releasing.md).
- **Hosts** are deployed by building the flake and switching them remotely. bellatrix (the desktop) and deneb (a sandbox) can be switched at any time. Every other host is switched deliberately, after review.
- **Rebuild over repair.** A host that drifts is rebuilt from its inventory entry and the flake: VMs from the template image, bare metal from a fresh install plus `converge`.

## Backups and state

- Durable service state lives in directories that NixOS declares through `homelab.managedDirectories`.
- Scheduled tasks back those directories up to the NAS and can restore them on a fresh host.
- Every scheduled task reports its last success, run and exit code as metrics. Prometheus alerts when one goes stale, and operator shows them on its tasks page.
