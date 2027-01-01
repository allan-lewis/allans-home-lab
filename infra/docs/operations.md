# Operations

## Overview

All operations in this repository are driven through the `Justfile`.

Commands wrap underlying tools:

- Terraform (VM lifecycle)
- NixOS (system convergence)
- Ansible (Linux convergence)
- Appliance-specific scripts

The goal is consistent, repeatable workflows.

---

## Common Workflows

### Create a NixOS VM

```bash
just nixos-vm-template
just all-terraform <host> apply 1
just nixos-switch <host>
```

---

### Update a NixOS Host

```bash
just nixos-switch <host>
```

---

### Rebuild a NixOS Host

```bash
just all-terraform <host> destroy 1
just all-terraform <host> apply 1
just nixos-switch <host>
```

---

### Create an Appliance VM (HAOS / TrueNAS)

```bash
just haos-boot-disk-capture <vmid>
just haos-vm-template
just all-terraform <host> apply 1
```

(TrueNAS follows the same pattern with `truenas-*` commands)

---

### Rebuild an Appliance VM

```bash
just all-terraform <host> destroy 1
just all-terraform <host> apply 1
```

---

### Create a Linux VM

```bash
just arch-iso
just arch-vm-template
just all-terraform <host> apply 1
just linux-converge "" "<host>"
```

(Ubuntu commands follow the same pattern minus the ISO step)

---

## Command Reference

### NixOS

- `just nixos-vm-template` — build/update base template
- `just nixos-switch <host>` — converge host

---

### Terraform

```bash
just all-terraform <host> apply 1
just all-terraform <host> destroy 1
```

- `1` = apply
- `0` = dry run

---

### Appliances

- `just haos-boot-disk-capture <vmid>`
- `just haos-vm-template`
- `just truenas-boot-disk-capture <vmid>`
- `just truenas-vm-template`
- `just truenas-attach-disks <vmid>`

---

### Linux / Ansible

- `just arch-iso`
- `just arch-vm-template`
- `just ubuntu-vm-template`
- `just linux-converge "" "<host>"`

---

## Dry Runs and Safety

- Terraform supports dry runs via `0`
- Prefer dry runs when:
  - creating new hosts
  - making destructive changes

---

## How Commands Fit Together

Typical flow:

- Template → Terraform → Converge

Differences by system:

- NixOS → converged via Nix
- Appliances → minimal convergence steps (e.g. TrueNAS disks)
- Linux → converged via Ansible

---

## Debugging / Recovery

- Re-run the failing command
- Use dry run where possible
- Check underlying tool:
  - Terraform for VM issues
  - NixOS for system issues
  - Ansible for Linux hosts

---

# Miscellaneous Operations

## Proxmox VE Updates

To apply minor version updates on Proxmox:

```bash
apt update
apt full-upgrade
```

Reboot if required.

---

## TrueNAS

### Run Prometheus Node Exporter

Compose file:

[`appliance/truenas/misc/node-exporter.compose.yaml`](../appliance/truenas/misc/node-exporter.compose.yaml)

Deploy using Docker Compose on the TrueNAS host.

---

### Media Sync Script

Script location:

[`appliance/truenas/misc/media-sync.sh`](../appliance/truenas/misc/media-sync.sh)

This is a custom script used to synchronize media data. It is specific to this environment and not intended to be generic.

---

## Run Node Exporter on Asustor NAS

This can be slightly picky across host reboots/upgrades.  The commands below will reliably get things back to a good state.

Cleanup existing container:

```bash
sudo docker rm node_exporter
```

Run Node Exporter:

```bash
sudo docker run -d --name node_exporter -p 9100:9100 --restart unless-stopped prom/node-exporter
```

---

## Restore a Postgres DB Dump

### Authentik

```bash
docker exec -i authentik-postgresql-1 pg_restore \
  -U authentik \
  -d authentik \
  --clean --if-exists \
  --no-owner --no-privileges \
  --exit-on-error \
  < /var/lib/postgres-db-dumps/authentik-20260507-050020.dump
```

### Immich

```bash
docker exec -i immich_postgres pg_restore \
  -U postgres \
  -d immich \
  --clean --if-exists \
  --no-owner --no-privileges \
  --exit-on-error \
  < /var/lib/postgres-db-dumps/immich-xxx.dump
```

A dump restores into the Postgres major it was taken from, or a newer one. Dumps taken on Postgres 19 (since 2027-01-01) don't restore into 14.

### Upgrade Immich across a Postgres major

The immich profile's version selects upstream's `docker-compose.yml`, which also sets the database image. When a release moves to a new Postgres major, a bump alone would start the new Postgres on the old data folder, and it would fail. Stage it with the module's `databaseImage` option, which layers a compose override over upstream's file. This is how v3.4.3 → v4.0.1 and Postgres 14 → 19 went (#785):

1. **Hold the database:** bump `immichVersion`, and set `databaseImage` to the current image, with its digest. Take a dump, then switch, and check for `No schema drift detected` in `immich_server`'s log.
2. **Upgrade Postgres:** set `databaseImage` to upstream's `-upgrade` image (for example `ghcr.io/immich-app/postgres:19-vectorchord1.5.0-upgrade`). Take a dump, then switch. `immich_postgres`'s log should show `Major upgrade … complete`. The server then rebuilds `clip_index` and `face_index`.
3. **Use upstream's image:** remove `databaseImage` and switch. Postgres finds the new cluster in `/srv/immich/postgres/<major>`.

The upgrade keeps the old cluster as `/srv/immich/postgres/<old>.bak`. Delete it once you're sure, but don't rely on it for a rollback: the upgrade drops the `vchord` extension before archiving it. Roll back by restoring the dump taken before step 2 into the old image. Rehearse first on deneb, restoring a dump into throwaway containers.

---

## Encrypt / Decrypt a File with GPG

Symmetric AES256 encryption using the passphrase in `BACKUP_ENCRYPTION_KEY`, supplied by Doppler.

Encrypt (writes `~/Downloads/file.json.gpg`, leaving the original in place):

```bash
just all-encrypt ~/Downloads/file.json
```

Decrypt (writes `~/Downloads/file.json`):

```bash
just all-decrypt ~/Downloads/file.json.gpg
```

Both take an optional output path as a second argument:

```bash
just all-decrypt ~/Downloads/file.json.gpg ~/Downloads/file-restored.json
```

Notes:

- Existing files are never overwritten; delete the target or pass a different output path.
- The recipe fails if `BACKUP_ENCRYPTION_KEY` is unset or empty, or if `gpg` isn't installed (`brew install gnupg`).
- Output files are created with `0600` permissions.
- A failed run (e.g. wrong key) leaves no partial output behind.

---

## Merge a Git Branch with Main

Checkout and update the main branch.

```
git checkout main
git pull origin main
```

Checkout target branch

```
git checkout <branch>
```

Merge with main.

```
git merge main
```

Push changes to the remote branch.

```
git push
```

---

## Release an App Image

App images are built and pushed by CI from git tags, not retagged by hand. For apps in this repository, see [docs/releasing.md](../../docs/releasing.md).
