# infra

The homelab's infrastructure: NixOS hosts, appliance VMs and sandbox VMs, all generated from one TOML inventory and deployed from git. Run recipes here (`just <recipe>`) or from the repository root (`just infra <recipe>`).

## Principles

- **The inventory is the source of truth.** Every host, managed or not, is a TOML file in [`inventory/hosts/`](inventory/hosts/), validated against [`inventory/schemas/host.schema.json`](inventory/schemas/host.schema.json). Unmanaged machines (the hypervisor, appliances, workstations) use `provisioner = "none"` and `converger = "manual"`, so no tool acts on them. Terraform, Ansible and the NixOS flake all consume state derived from it, and none of them owns a host's definition.
- **Rebuild over repair.** Hosts are rebuilt from the inventory and the flake rather than patched by hand. A drifted host is a reason to rebuild it.
- **Separate layers.** Each layer has one tool and its own folder:
  - Terraform manages the VM: disks and networking;
  - NixOS (or Ansible) manages the system;
  - the workloads run as NixOS services or containers.

## What's here

| Folder | What it manages | Docs |
|---|---|---|
| [`inventory/`](inventory/) | Host definitions and their schema | |
| [`nixos/`](nixos/) | The flake, plus per-host configs, profiles (what a host runs) and modules (how). This is where almost all hosts live. | [NixOS](docs/nixos.md) |
| [`appliance/`](appliance/) | Home Assistant OS and TrueNAS VMs, from captured boot disks, through templates, to Terraform | [Appliances](docs/appliances.md) |
| [`linux/`](linux/) | Ubuntu and Arch sandbox VMs: Terraform for the VM, Ansible for the system | [Linux VMs](docs/linux.md) |
| [`shared/`](shared/) | Terraform modules and scripts used by more than one layer, including the inventory renderer | |
| [`dotfiles/`](dotfiles/) | Shell and editor config shared across every OS | |
| [`artifacts/`](artifacts/) | Appliance boot-disk capture and template tooling | [Appliances](docs/appliances.md) |

## Common tasks

```bash
just nixos-check <host>       # build a host's system without touching it
just nixos-test <host>        # activate it, without making it the boot default
just nixos-switch <host>      # activate it and make it the boot default
just linux-converge "" vega   # run Ansible against a sandbox VM
just --list                   # everything else
```

[Operations](docs/operations.md) is the command reference, with the common workflows: creating, updating and rebuilding hosts, Proxmox and TrueNAS upkeep, and restoring database dumps.

- **Switching:** bellatrix and deneb can be switched at any time. Every other host is switched on purpose, then checked.
- **Secrets:** host secrets are sops-encrypted beside the profile that uses them. Most recipes run under Doppler.
