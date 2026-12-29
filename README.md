# Allan's Home Lab

One repository for a self-hosted homelab: the infrastructure that runs it, and the three apps that watch it and run it.

```mermaid
flowchart LR
  herald["herald<br/><sub>Go · every host</sub>"] -- metrics --> prom[(Prometheus)]
  gatus[(Gatus)] -- checks --> prom
  prom --> watchman["watchman<br/><sub>Java · API + authorization</sub>"]
  am[(Alertmanager)] --> watchman
  gh[(GitHub)] --> watchman
  watchman -- "OpenAPI contract" --> operator["operator<br/><sub>Rust · web UI</sub>"]
  operator --> you((you))
```

| | What it is | Language |
|---|---|---|
| **[infra](infra/)** | NixOS hosts, appliance VMs and sandbox VMs, all driven from a TOML inventory | Nix, Terraform, Ansible |
| **[herald](apps/herald/)** | Runs on every host and announces its state: public IP, NixOS generations | Go |
| **[watchman](apps/watchman/)** | Gathers operations data and decides who may see it or act on it | Java (Spring Boot) |
| **[operator](apps/operator/)** | The web front end: a public status page, plus private operations pages behind Authentik | Rust (Leptos + Axum) |

Each app is named for its role: **herald** announces, **watchman** watches, and **operator** is where you act. They're written in three languages on purpose.

## Quick start

```bash
just                              # every recipe, in every project
just infra nixos-check deneb      # build a host's system without deploying it
just infra nixos-switch deneb     # ...and deploy it
just operator dev                 # run the web UI locally
```

Each project's `Justfile` is loaded as a module of the root one, so recipes run in their own folder. Most `infra` recipes need Doppler for secrets.

## How it hangs together

- **Git is the source of truth.** Hosts are rebuilt from this repository rather than patched in place. A deploy is a commit plus a switch.
- **Apps release on their own.** An `<app>/vX.Y.Z` tag publishes an image, Renovate opens the bump PR in `infra/`, and a host switch deploys it.
- **Renovate tracks every dependency,** in every project.
- **Interfaces between projects are written down.** Metrics, labels and APIs that one project relies on from another are listed in [contracts](docs/contracts.md). Changing one is a major version bump.

## Documentation

| Read | For |
|---|---|
| [Architecture](docs/architecture.md) | The fleet, what runs where, how data and logins flow |
| [Development](docs/development.md) | Toolchains, CI, Renovate, branches and PRs, secrets |
| [Releasing](docs/releasing.md) | Versioning, tags, publishing and deploying an app |
| [Monthly maintenance](docs/maintenance/README.md) | Renovate PRs, the maintenance branch, host-by-host operations, the monthly release, and each host's version history |
| [Contracts](docs/contracts.md) | Every interface between projects, and who consumes it |
| [infra](infra/README.md) | NixOS, appliances, sandbox VMs and day-to-day operations |
| [herald](apps/herald/README.md) · [watchman](apps/watchman/README.md) · [operator](apps/operator/README.md) | Each app's design, configuration and local development |
