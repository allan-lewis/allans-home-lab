#!/usr/bin/env bash
# Bring back an appliance VM that set-aside.sh moved aside, when its
# replacement doesn't work out.
#
#   roll-back.sh <host> <old-vmid> <0|1>
#     0  show what would happen (default; read-only)
#     1  do it
#
# Doing it:
#   1. shuts the new VM (named <host>) down cleanly, removes its data-disk lines and
#      drops it from Terraform's state; it is NOT deleted, so it can be examined
#      (delete it by hand afterwards)
#   2. renames the old VM back to <host> (onboot stays 0, as Terraform sets every VM)
#   3. reattaches the data disks to it (attach-disks.sh, which refuses any disk
#      another VM's configuration still has)
#   4. imports it into the host's Terraform state, and starts it
set -euo pipefail

HOST="${1:?Usage: $0 <host> <old-vmid> <0|1>}"
OLD="${2:?Usage: $0 <host> <old-vmid> <0|1>}"
APPLY="${3:-0}"
[[ "$APPLY" == 0 || "$APPLY" == 1 ]] || { echo "ERROR: third argument must be 0 (show) or 1 (do it)" >&2; exit 2; }

: "${PVE_SSH_IP:?Missing PVE_SSH_IP}"
REMOTE="${PROXMOX_USER:-root}@${PVE_SSH_IP#*://}"
REMOTE="${REMOTE%/}"
SSH_OPTS="${PROXMOX_SSH_OPTS:--o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR}"
pve() { ssh ${SSH_OPTS} "${REMOTE}" "$@"; }

source shared/terraform/host-state.sh

MANIFEST=".build/inventory/proxmox/${HOST}.json"
[[ -f "$MANIFEST" ]] || { echo "ERROR: $MANIFEST not found (run all-inventory-build)" >&2; exit 1; }
mapfile -t SLOTS < <(jq -r --arg h "$HOST" '.hosts[$h].proxmox.disks.devices[]? | .slot' "$MANIFEST")
NODE="$(jq -r --arg h "$HOST" '.hosts[$h].terraform.node // empty' ".build/inventory/terraform/${HOST}.json")"
[[ -n "$NODE" ]] || { echo "ERROR: no terraform.node for $HOST" >&2; exit 1; }

OLD_NAME="$(pve "qm config $OLD" | awk -F': ' '/^name:/ {print $2}')"
[[ "$OLD_NAME" == "${HOST}-old-"* ]] || { echo "ERROR: VM $OLD is '$OLD_NAME', not a set-aside ${HOST}-old-* VM" >&2; exit 1; }
OLD_STATUS="$(pve "qm status $OLD" | awk '{print $2}')"
echo "==> Old VM: $OLD ($OLD_NAME, $OLD_STATUS)"

mapfile -t NEW < <(pve "qm list" | awk -v h="$HOST" 'NR>1 && $2==h {print $1}')
[[ ${#NEW[@]} -le 1 ]] || { echo "ERROR: more than one VM named $HOST: ${NEW[*]}" >&2; exit 1; }
NEWID="${NEW[0]:-}"
echo "==> New VM: ${NEWID:-none}"

tf_host_init "$HOST"
ADDR="$(tf_host_vm_address)"
echo "==> Terraform state: ${ADDR:-empty}"
# Where the old VM goes back: the new VM's address, or (if set-aside left the state
# empty and no new VM got into it) the address every Terraform-made VM has.
IMPORT_ADDR="${ADDR:-module.factory.module.cloudinit[\"${HOST}\"].proxmox_virtual_environment_vm.vm}"
echo "==> Will import the old VM as: $IMPORT_ADDR"

echo
echo "==> Plan:"
[[ -n "$NEWID" ]] && echo "    new VM $NEWID: shut down cleanly, data-disk lines removed, dropped from state (kept, not deleted)"
echo "    old VM $OLD: renamed $HOST, data disks reattached, imported into state, started"

if [[ "$APPLY" != 1 ]]; then
  echo
  echo "Nothing changed (run with 1 to do it)."
  exit 0
fi

if [[ -n "$NEWID" ]]; then
  if [[ "$(pve "qm status $NEWID" | awk '{print $2}')" == "running" ]]; then
    echo "==> Shutting down new VM $NEWID cleanly (up to 5 minutes)"
    pve "qm shutdown $NEWID --timeout 300"
  fi
  [[ "$(pve "qm status $NEWID" | awk '{print $2}')" == "stopped" ]] || { echo "ERROR: new VM $NEWID isn't stopped; nothing else was changed" >&2; exit 1; }
  CFG="$(pve "qm config $NEWID")"
  for slot in "${SLOTS[@]}"; do
    if grep -qE "^scsi${slot}:" <<<"$CFG"; then
      echo "==> Removing scsi${slot} from new VM $NEWID"
      pve "qm set $NEWID --delete scsi${slot}"
    fi
  done
  pve "qm set $NEWID --onboot 0 --name ${HOST}-failed-$(date +%Y%m%d)"
  if [[ -n "$ADDR" ]]; then
    echo "==> Removing $ADDR from Terraform's state"
    (cd "$TF_DIR" && terraform state rm "$ADDR")
  fi
fi

echo "==> Renaming VM $OLD back to $HOST"
pve "qm set $OLD --name $HOST"

echo "==> Reattaching the data disks to VM $OLD"
bash appliance/scripts/attach-disks.sh "$OLD"

echo "==> Importing VM $OLD into ${HOST}'s state as $IMPORT_ADDR"
(cd "$TF_DIR" && terraform import "${tf_vars[@]}" "$IMPORT_ADDR" "${NODE}/${OLD}")

echo "==> Starting VM $OLD"
pve "qm start $OLD"
echo
echo "Done. $HOST is VM $OLD again. Check its pools and NFS exports, then the clients."
echo "Before any later all-terraform $HOST apply 1, check apply 0: the imported VM wasn't"
echo "created by this Terraform, so the plan may want to change or replace it."
