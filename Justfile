# justfile

set shell := ["bash", "-eu", "-o", "pipefail", "-c"]
set dotenv-load := true

ci := env_var_or_default("CI", "false")
force_doppler := env_var_or_default("FORCE_DOPPLER", "0")
doppler := env_var_or_default("DOPPLER", "1")

run_prefix := if doppler == "0" {
  ""
} else if ci == "true" {
  if force_doppler == "1" {
    "doppler run --"
  } else {
    ""
  }
} else {
  "doppler run --"
}

#############################
#### GENERAL/CROSS-OS #######
#############################

# Remove all non-versioned build artifacts and temporary files
all-clean:
  {{run_prefix}} shared/scripts/clean.sh

# Perform runway checks to validate that VMs can be managed
all-runway:
  {{run_prefix}} shared/scripts/runway.sh

# Render invetory artifacts
all-inventory-build:
	uv run --with jsonschema python3 shared/scripts/render-inventory.py

#Apply or destroy a Proxmox VM using Terraform
all-terraform host action approve="0": all-inventory-build
  {{run_prefix}} shared/terraform/provision.sh "{{host}}" "{{action}}" "{{approve}}"

# Encrypt a file with GPG using BACKUP_ENCRYPTION_KEY (default output: <input>.gpg)
all-encrypt input output="":
  {{run_prefix}} shared/scripts/gpg-crypt.sh encrypt "{{input}}" {{ if output == "" { "" } else { quote(output) } }}

# Decrypt a GPG file using BACKUP_ENCRYPTION_KEY (default output: <input> without .gpg)
all-decrypt input output="":
  {{run_prefix}} shared/scripts/gpg-crypt.sh decrypt "{{input}}" {{ if output == "" { "" } else { quote(output) } }}

# Upgrade Terraform provider/module versions for host provisioning (init only, no plan/apply)
all-terraform-upgrade:
  {{run_prefix}} shared/terraform/init-upgrade.sh

#############################
#### ARCH ###################
#############################

# Put a custom, bootable Arch ISO onto Proxmox
arch-iso update_stable="yes":
  {{run_prefix}} linux/scripts/iso-arch.sh "{{update_stable}}"

# Prepare a Proxmox VM template suitable for Arch installations
arch-vm-template update_stable="yes":
  {{run_prefix}} linux/scripts/vm-template-arch.sh "{{update_stable}}"

#############################
#### HARDWARE ###############
#############################

# Render 3D-printable models to STL under hardware/build (optionally with PNG previews)
hw-render target="." preview="no":
  hardware/scripts/render.sh "{{target}}" "{{preview}}"

#############################
#### HAOS ###################
#############################

# Export a HAOS Proxmox VM's boot disk to an S3 bucket
haos-boot-disk-capture vmid update_stable="yes":
  {{run_prefix}} appliance/scripts/boot-disk-capture.sh "haos" "gitops-homelab-orchestrator-disks" "proxmox-images" "{{vmid}}" "{{update_stable}}"

# Prepare a Proxmox VM template for cloning HAOS VMs
haos-vm-template update_stable="yes":
  {{run_prefix}} appliance/scripts/vm-template.sh haos {{update_stable}}

#############################
#### LINUX ##################
#############################

# Fully converge a group of Ubuntu hosts
linux-converge tags="" limit="": all-inventory-build
  {{run_prefix}} linux/scripts/ansible-playbook.sh "playbooks/converge-linux.yaml" "{{tags}}" "{{limit}}"

#############################
#### NIXOS ##################
#############################

# Prepare a custom bootable ISO for installing NixOS on a bare metal VM
nixos-iso hostname disk iface ip:
  {{run_prefix}} nixos/scripts/iso.sh {{hostname}} {{disk}} {{iface}} {{ip}}

# Prepare a Proxmox VM template for cloning NixOS VMs
nixos-vm-template update_stable="yes":
  {{run_prefix}} nixos/scripts/vm-template.sh {{update_stable}}

# Check NixOS config/build without applying anything to the remote host
nixos-check host: all-inventory-build
    ./nixos/scripts/converge.sh {{host}} check

# Build and temporarily apply new configuration to a remote host
nixos-test host: all-inventory-build
  {{run_prefix}} ./nixos/scripts/converge.sh {{host}} test

# Build and permanently apply new configuration to a remote host
nixos-switch host: all-inventory-build
  {{run_prefix}} ./nixos/scripts/converge.sh {{host}} switch

# Create or edit a SOPS-encrypted secret
nixos-sops-secret secret:
  {{run_prefix}} sops {{secret}}

# Refresh nixos/flake.lock (all inputs, or one with input=<name>) and show the diff
nixos-flake-update input="":
  ./nixos/scripts/flake-update.sh "{{input}}"

#############################
#### TRUENAS ################
#############################

# Export a TrueNAS Proxmox VM's boot disk to an S3 bucket
truenas-boot-disk-capture vmid update_stable="yes":
  {{run_prefix}} appliance/scripts/boot-disk-capture.sh "truenas" "gitops-homelab-orchestrator-disks" "proxmox-images" "{{vmid}}" "{{update_stable}}"

# Attach physical disks to a TrueNAS host
truenas-attach-disks vmid: all-inventory-build
  {{run_prefix}} appliance/scripts/attach-disks.sh "{{vmid}}" "truenas" "nas"

# Prepare a Proxmox VM template for cloning TrueNAS VMs
truenas-vm-template update_stable="yes":
  {{run_prefix}} appliance/scripts/vm-template.sh truenas {{update_stable}}

#############################
#### UBUNTU #################
#############################

# Prepare a Proxmox VM template suitable for Ubuntu installations
ubuntu-vm-template update_stable="yes":
  {{run_prefix}} linux/scripts/vm-template-ubuntu.sh {{update_stable}}
