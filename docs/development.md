# Development

How work happens in this repository: the tools, the checks, and the path from a branch to a deployed change.

## Layout

```
allans-home-lab/
├── README.md  CLAUDE.md  Justfile      root Justfile loads each project as a module
├── renovate.json  .sops.yaml
├── .github/workflows/                  one path-filtered workflow per app
├── docs/                               docs that span projects
├── infra/                              inventory, NixOS, Terraform, Ansible, appliances
└── apps/
    ├── herald/                         Go
    ├── watchman/                       Java (Spring Boot, Gradle)
    └── operator/                       Rust (Leptos + Axum)
```

Each project has its own `README.md` for people and its own `CLAUDE.md` for Claude Code. It also has its own `Justfile`, which the root `Justfile` loads as a module.

## Tools

Bellatrix, the development desktop, gets every toolchain from its NixOS `devops` profile, so a fresh install is ready after one switch:
- `just`, Doppler, sops and `gh`;
- Go;
- Java;
- Rust, with the `wasm32-unknown-unknown` target and `trunk`.

The same profile keeps a checkout of each repository under `~/src`, pulling `main` hourly and after every switch. It skips any checkout that is dirty, ahead of `main`, or on another branch.

```bash
just                         # list every recipe
just <project> <recipe>      # run a project's recipe from the repository root
```

Each app's README covers its local run and test recipes, and the ports it uses for development.

## Checks

Every app has a workflow, `.github/workflows/<app>.yml`. It runs on pull requests and pushes to `main` that touch that app, and on the app's release tags.

| App | Checks |
|---|---|
| herald | `gofmt`, `go vet`, `go test -race`, `docker build` |
| watchman | `./gradlew check`: Spotless formatting, compile with `-Werror`, the tests (including that `openapi.json` is current). Then `docker build` |
| operator | `cargo fmt --check`, clippy on the server and the WASM frontend, `cargo test --bin server` (including the contract test against watchman's `openapi.json`), `docker build`. It also runs when `apps/watchman/openapi.json` changes |

`infra/` has no CI. Check a NixOS change locally before merging it: `just infra nixos-check <host>` evaluates the host's full system (`system.build.toplevel`) without building it or touching the host. That catches unknown options, failed assertions and missing files or packages; `nixos-test` or `nixos-switch` then builds it.

## Dependencies

Renovate tracks every dependency in every project: Go modules, Gradle, Cargo, Nix flake inputs, container images, Terraform providers and GitHub Actions. Regex managers in `renovate.json` cover the versions that only live in strings:
- **immich and authentik,** whose pinned version also selects the upstream compose file fetched at service start;
- **node_exporter,** in the Ansible role.

- **Lock files:** a weekly lock-file maintenance PR refreshes `Cargo.lock` and `.terraform.lock.hcl` within their existing ranges.
- **Dashboard:** the Dependency Dashboard issue lists everything pending.
- **Merging:** a bump PR is merged like any other change. For an app image, merging it is the deploy decision. See [releasing](releasing.md).

## Branches and pull requests

- **Every change goes through a pull request to `main`,** and the repository owner merges it.
- **Branches** are short-lived, one per PR, and named for what they do (e.g. `feature/zokor`). Renovate's are `renovate/*`.
- **PR titles** say what the change does.
- **Dependent changes** in one project and its consumers ship in the same PR where they can. See [contracts](contracts.md).
- **Releases** are tags on `main`, never on a branch.

## Deploying

A NixOS host is deployed by switching it to the configuration on `main`:

```bash
just infra nixos-test <host>      # activate without making it the boot default
just infra nixos-switch <host>    # activate and make it the boot default
```

- **Who can switch:** bellatrix and deneb can be switched whenever it helps. Every other host is switched on purpose, one at a time, and checked afterwards.
- **Reboots:** a switch that needs one shows up as `nixos_system_booted_is_current 0`, and in the `NixOSCurrentGenerationNotBooted` alert.
- **Monthly maintenance** follows its own workflow, with a maintenance branch, host by host, ending in a repo-wide release. See [maintenance](maintenance/README.md).
- **More:** [infra/docs/nixos.md](../infra/docs/nixos.md) covers provisioning VMs, bringing up bare metal, secrets and keeping `flake.lock` fresh.

## Secrets

- **Host secrets** are sops-encrypted files beside the NixOS profile that uses them, and sops-nix decrypts them on the host. The rules in `.sops.yaml` cover `infra/` only.
- **Workflow and recipe secrets** live in Doppler (`homelab` / `prd`), which most `infra` recipes run under.
- **CI publishing** uses `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`, copied from Doppler into repository secrets.
- **Never commit a secret in plain text,** or paste one into an issue, a PR or a chat. Tests use documentation addresses (RFC 5737) rather than the real public IP.
