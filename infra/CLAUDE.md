# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in `infra/`.

## Overview

The homelab's infrastructure, under `infra/` of the allans-home-lab monorepo: NixOS hosts (primary), appliance VMs (Home Assistant, TrueNAS) and legacy Arch/Ubuntu VMs, all driven from a TOML inventory. The 3D-printed rack hardware lives in the separate `allan-lewis/3d-printing` repository. This directory's `Justfile` is the entry point for every workflow: run `just <recipe>` here, or `just infra <recipe>` from the repository root; `just --list` shows the recipes. Detailed docs live in `docs/` (`nixos.md`, `appliances.md`, `linux.md`, `operations.md`). Paths below are relative to `infra/`.

## Commands

```bash
just all-inventory-build              # validate inventory TOML against the schema and render .build/inventory/
just all-terraform <host> apply 0     # Terraform dry run; 1 applies (also: destroy)
just nixos-check <host>               # evaluate a host's full system (no build, host untouched)
just nixos-test <host>                # remote build + temporary activation
just nixos-switch <host>              # remote build + permanent switch
just nixos-flake-update [input]       # refresh nixos/flake.lock (one input, or all) and print the diff
just linux-converge "<tags>" "<host>" # Ansible converge of legacy Linux hosts
```

- Most recipes run under `doppler run --` for secrets. Set `DOPPLER=0` to run without Doppler; in CI (`CI=true`) Doppler is skipped unless `FORCE_DOPPLER=1`.
- Recipes that need host data depend on `all-inventory-build`, which needs `uv` (it runs `uv run --with jsonschema`).
- There is no test suite or linter; validation is the inventory schema check, `nixos-check` and Terraform dry runs.

## Architecture

**Inventory is the source of truth.** Each host is `inventory/hosts/<host>.toml`, validated against `inventory/schemas/host.schema.json`. `shared/scripts/render-inventory.py` renders tool-specific JSON into `.build/inventory/{terraform,ansible,proxmox}/` (gitignored). Tools consume that derived state rather than owning host config.

**Unmanaged hosts are listed too.** Machines this repo doesn't provision or configure are in the inventory so it covers every machine, for the monthly checklist (#817) among other things. That covers the Proxmox hypervisor, the HAOS, TrueNAS, ADM and Batocera boxes, and the workstations. They use `platform = "hypervisor"` or `"workstation"` (or `"appliance"` with a variant), `provisioner = "none"` and `converger = "manual"`. That keeps them out of Terraform, Ansible and the NixOS flake: the renderer only emits Terraform/Proxmox JSON for `provisioner = "terraform"` and Ansible inventory for `converger = "ansible"`. Most carry no IPs (DNS is the source); the workstations electra and christine record their fixed addresses. None carry `resources`, which the schema only requires for Terraform-provisioned hosts.

The repo separates three questions:
- Inventory: what is this host?
- Terraform (`shared/terraform/`, Proxmox): does the VM exist?
- NixOS / Ansible: is the OS configured correctly?

**NixOS** (`nixos/`):
- `flake.nix` defines every host with `mkHost "<name>" { }`. `mkHost` reads the host's inventory TOML directly and passes values such as `hostName`, `hostInterface`, `hostIp4Address`, `hostIp4Gateway`, `hostDns` and `nixosVersion` to modules as `specialArgs`. Per-host overrides go in the `mkHost` argument set.
- **Staged version rollouts:** the unsuffixed `nixpkgs`/`home-manager`/`sops-nix` inputs are the fleet-wide default version (26.11 today, with no rollout in progress). To pilot the next NixOS release, add `-<version>` suffixed sidecar inputs (e.g. `nixpkgs-2705`) and point individual hosts at them with `nixpkgsFlake`/`homeManagerFlake`/`sopsNixFlake`/`hostNixosVersion` in their `mkHost` call. Promote hosts one at a time, then delete the sidecars and point the unsuffixed inputs at the new version, instead of keeping both around. Moving lock entries across (rather than re-locking) keeps that last step a no-op: every host's `system.build.toplevel` stays identical. The 26.11 rollout (issue #544) went this way. Note: nixpkgs cuts its `nixos-<version>` release branch weeks ahead of the official release, but home-manager typically doesn't cut `release-<version>` until *after* that release ships — track `master` on the sidecar in the meantime, since all declared flake inputs must resolve for *any* host to build/check.
- A new host needs an inventory TOML, a `mkHost` entry and `nixos/hosts/<host>/{default.nix,hardware-configuration.nix}`. For bare metal, `converge.sh` fetches the hardware config from the host; for VMs it comes from `nixos/template/`. A switch can therefore change files that need committing.
- `modules/` are reusable building blocks, including the `bare-metal` / `virtual-machine` bases and custom `homelab.*` options under `modules/homelab-modules/`. `profiles/` are service bundles that hosts import. Host `default.nix` files compose profiles and modules.
- Builds are remote: `nixos/scripts/converge.sh` reads the target IP from `.build/inventory/terraform/<host>.json` and builds on the target host.
- Secrets use sops-nix with an age key; `.sops.yaml` encrypts `*.yaml` and `*.env` files. Edit them with `just nixos-sops-secret <file>`.
- **Gatus** runs independently on both `castor` and `deneb` (`hosts/<host>/gatus.nix`); they are deliberately allowed to diverge rather than kept in sync, so don't assume editing one should update the other without asking. Endpoints meant for a public SLO display carry an `extra-labels` block (`slo_public`, `slo_name`, `slo_desc`, `slo_url`) that surfaces as real Prometheus labels on `gatus_results_*` metrics — follow this convention for any new endpoint that should appear there. Gatus reuses pooled HTTPS connections for its checks, so `[CERTIFICATE_EXPIRATION]`/`gatus_results_certificate_expiration_seconds` can report a stale (pre-renewal) cert for a while after Traefik actually renews one; check Traefik's ACME log and the live cert (`openssl s_client`) before assuming a renewal problem, and restart `gatus.service` to clear it.

**Networking:** most hosts sit on `192.168.10.0/24` with DNS at `192.168.10.1`, which resolves internal `*.ip.allanshomelab.com`/`*.hosts.allanshomelab.com` names. `regulus` is the exception — it's on its own `192.168.30.0/24` segment behind a UniFi VPN tunnel with its own gateway/DNS (`192.168.30.1`); if that VPN client is paused or the tunnel drops, regulus loses DNS resolution for everything on the main LAN (including the NAS) while still routing/pinging fine, which looks like a DNS server issue but is actually a VPN state issue — check the UniFi VPN client before chasing DNS config.

**Appliances** (`appliance/`) follow a different lifecycle: capture the boot disk to S3, turn it into a Proxmox template, then provision with Terraform. They have minimal post-provisioning convergence.
