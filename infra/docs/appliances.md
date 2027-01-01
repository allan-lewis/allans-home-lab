# Appliances

## Overview

This section covers management of appliance-style virtual machines.

Currently supported:

- Home Assistant OS (HAOS)
- TrueNAS Scale

These systems differ from NixOS hosts:

- The operating system is not managed declaratively
- The system state is tied to a boot disk image
- Lifecycle is driven by disk capture, templates, and VM provisioning

---

## Mental Model

Appliances are image-driven.

The workflow is:

1. Capture a boot disk from a known-good VM
2. Store that disk in S3
3. Create a Proxmox VM template from that disk
4. Use Terraform to create or destroy VMs from that template

Terraform manages the VM lifecycle.

The appliance manages its own internal state.

---

# Home Assistant OS (HAOS)

## Create a HAOS VM

### 1. Capture Boot Disk

Capture a known-good HAOS VM boot disk and upload it to S3:

```bash
just haos-boot-disk-capture 101
```

Argument is the Proxmox VM ID, and the VM at the target id must be stopped propr to running this command.  By default S3 details will be recorded in `appliance/haos/spec/disk-capture-stable.json`.

---

### 2. Create Template

Create a Proxmox VM template from the captured disk:

```bash
just haos-vm-template
```

This pulls the disk from S3 and registers a reusable template.  By default template details will be recorded in `appliance/haos/spec/vm-template-stable.json`.

---

### 3. Create VM

Provision the VM using Terraform:

```bash
just all-terraform <hostname> apply 1
```

- Use `0` instead of `1` for a dry run
- This creates the VM from the HAOS template

---

### 4. Boot and Validate

Once created:

- Access the HAOS web UI
- Complete any post-boot setup if required (it generally won't be)

---

## Update / Rebuild HAOS

HAOS manages its own updates internally.

If you need to rebuild:

```bash
just all-terraform <hostname> destroy 1
just all-terraform <hostname> apply 1
```

This recreates the VM from the current template.

---

## Notes (HAOS)

- No meaningful OS-level management from this repo
- Treat as a black box after provisioning
- All configuration happens via the HA UI

---

# TrueNAS Scale

## Create a TrueNAS VM

### 1. Capture Boot Disk

Capture a known-good TrueNAS boot disk:

```bash
just truenas-boot-disk-capture 100
```

By default S3 details will be recorded in `appliance/truenas/spec/disk-capture-stable.json`.

---

### 2. Create Template

Create a template from the captured disk:

```bash
just truenas-vm-template
```

By default template details will be recorded in `appliance/truenas/spec/vm-template-stable.json`.

---

### 3. Create VM

Provision the VM:

```bash
just all-terraform <hostname> apply 1
```

- Use `0` for a dry run

---

### 4. Attach Data Disks

Attach physical disks for storage pools:

```bash
just truenas-attach-disks 101
```

Argument is the VM ID.

Disk definitions are sourced from inventory.

Example:
[`inventory/hosts/pennywise.toml`](../inventory/hosts/pennywise.toml)

From the VM ID, the system:

- resolves the hostname
- loads the corresponding inventory file
- attaches the configured disks

These disks are separate from the boot disk and are used to build storage pools.

---

## Update / Rebuild TrueNAS

The old VM is moved aside rather than destroyed, so it can be brought back if the
new one doesn't work out. Run each command with `0` first to see what it would do:

```bash
just truenas-set-aside <hostname> 1    # clean shutdown, data disks detached, onboot=0,
                                       # renamed <hostname>-old-<date>, dropped from Terraform state
just all-terraform <hostname> apply 1  # a new VM from the stable template, next to the old one
just truenas-attach-disks <new vmid>   # refuses any disk another VM still has
```

Start it, and check the pools import and the shares are back. If it goes wrong:

```bash
just truenas-roll-back <hostname> <old vmid> 1
```

That shuts the new VM down and detaches its disks (keeping it, renamed
`<hostname>-failed-<date>`, to examine), then renames the old VM back, reattaches the
disks, imports it into Terraform's state and starts it. Check `all-terraform <hostname>
apply 0` before any later apply, since the imported VM wasn't created by this Terraform.

Once the new VM has proven out, delete the old one in Proxmox by hand.

The old and new VMs share the inventory's MAC address (and so the DHCP-reserved IP),
so they must never run at the same time. Terraform gives every VM `on_boot = false`, and
set-aside makes sure the old one has `onboot=0`, so neither starts with sirius.

Important:

- Data lives on attached disks
- Boot disk can be replaced without losing pools
- Pools must be re-imported if necessary

---

## Notes (TrueNAS)

- Disk identity matters — avoid changing device mappings
- Pools depend on consistent disk visibility
- Be careful when modifying disk assignments in Proxmox

---

# Shared Workflow Reference

## Capture Boot Disk

Commands:

```bash
just truenas-boot-disk-capture <vmid>
just haos-boot-disk-capture <vmid>
```

This:

- extracts the VM boot disk
- uploads it to S3
- prepares it for template creation
- writes S3 disk coordinates to a JSON manifest

---

## Create Template

Commands:

```bash
just truenas-vm-template
just haos-vm-template
```

This:

- downloads the disk from S3
- registers a Proxmox template
- makes it available to Terraform
- writes template coordinates to a JSON manifest

---

## Terraform Lifecycle

Create VM:

```bash
just all-terraform <hostname> apply 1
```

Destroy VM:

```bash
just all-terraform <hostname> destroy 1
```

- Use `0` for dry runs
- Terraform controls VM lifecycle only

---

# Gotchas / Notes

- Template drift requires rebuilding templates, not just VMs
- VM recreation does not update templates automatically
- Disk sizing must match expectations when creating templates
- Proxmox device naming can change — verify mappings
