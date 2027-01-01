#!/usr/bin/env bash
# Move an appliance VM with passthrough data disks (polaris) aside before a
# rebuild, instead of destroying it, so it can be brought back if the new VM
# doesn't work out. See docs/maintenance/checklist.yaml (truenas-rebuild).
#
#   set-aside.sh <host> <0|1>
#     0  show what would happen (default; read-only)
#     1  do it
#
# Doing it:
#   1. shuts the VM down cleanly (never a hard stop; it aborts if that fails)
#   2. removes its passthrough data-disk lines (the disks themselves are untouched),
#      so they can be attached to the new VM without being on two VMs at once
#   3. sets onboot=0 and renames it <host>-old-<yyyymmdd>
#   4. removes it from the host's Terraform state, so `all-terraform <host> apply 1`
#      creates a new VM next to it instead of replacing it
# Its boot disk, configuration and VMID are kept. roll-back.sh reverses it.
set -euo pipefail

HOST="${1:?Usage: $0 <host> <0|1>}"
APPLY="${2:-0}"
[[ "$APPLY" == 0 || "$APPLY" == 1 ]] || { echo "ERROR: second argument must be 0 (show) or 1 (do it)" >&2; exit 2; }

: "${PVE_SSH_IP:?Missing PVE_SSH_IP}"
REMOTE="${PROXMOX_USER:-root}@${PVE_SSH_IP#*://}"
REMOTE="${REMOTE%/}"
SSH_OPTS="${PROXMOX_SSH_OPTS:--o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR}"
pve() { ssh ${SSH_OPTS} "${REMOTE}" "$@"; }

source shared/terraform/host-state.sh

MANIFEST=".build/inventory/proxmox/${HOST}.json"
[[ -f "$MANIFEST" ]] || { echo "ERROR: $MANIFEST not found (run all-inventory-build)" >&2; exit 1; }
mapfile -t SLOTS < <(jq -r --arg h "$HOST" '.hosts[$h].proxmox.disks.devices[]? | "\(.slot) \(.by_id)"' "$MANIFEST")
[[ ${#SLOTS[@]} -gt 0 ]] || { echo "ERROR: no passthrough disks for $HOST in $MANIFEST" >&2; exit 1; }

echo "==> Finding the VM named '$HOST' on Proxmox"
mapfile -t IDS < <(pve "qm list" | awk -v h="$HOST" 'NR>1 && $2==h {print $1}')
[[ ${#IDS[@]} -eq 1 ]] || { echo "ERROR: expected exactly one VM named '$HOST', found ${#IDS[@]}: ${IDS[*]:-none}" >&2; exit 1; }
VMID="${IDS[0]}"
STATUS="$(pve "qm status $VMID" | awk '{print $2}')"
CFG="$(pve "qm config $VMID")"
echo "    VMID $VMID, $STATUS, $(grep -E '^onboot:' <<<"$CFG" || echo 'onboot: (default)')"

echo "==> Its passthrough data disks (from the inventory)"
for s in "${SLOTS[@]}"; do
  slot="${s%% *}"; by_id="${s#* }"
  line="$(grep -E "^scsi${slot}:" <<<"$CFG" || true)"
  if [[ -z "$line" ]]; then
    echo "    scsi${slot}: not attached"
  elif grep -qF "/dev/disk/by-id/${by_id}" <<<"$line"; then
    echo "    scsi${slot}: ${by_id} (will be removed from this VM)"
  else
    echo "ERROR: scsi${slot} holds something other than ${by_id}: $line" >&2; exit 1
  fi
done

echo "==> Its Terraform state"
tf_host_init "$HOST"
ADDR="$(tf_host_vm_address)"
if [[ -z "$ADDR" ]]; then
  echo "    no VM in ${HOST}'s state (nothing to forget)"
else
  STATE_VMID="$( (cd "$TF_DIR" && terraform state show "$ADDR") | awk -F' = ' '/^ *vm_id *=/ {gsub(/[ "]/,"",$2); print $2; exit}')"
  echo "    $ADDR (vm_id $STATE_VMID)"
  [[ "$STATE_VMID" == "$VMID" ]] || { echo "ERROR: Terraform's VM ($STATE_VMID) isn't the VM named $HOST ($VMID); stopping" >&2; exit 1; }
fi

NEW_NAME="${HOST}-old-$(date +%Y%m%d)"
echo
echo "==> Plan: VM $VMID ($HOST) will be shut down cleanly, lose its data-disk lines,"
echo "    get onboot=0, be renamed $NEW_NAME, and be dropped from Terraform's state."
echo "    Its boot disk stays. Roll back with: just infra truenas-roll-back $HOST $VMID 1"

if [[ "$APPLY" != 1 ]]; then
  echo
  echo "Nothing changed (run with 1 to do it)."
  exit 0
fi

echo
if [[ "$STATUS" == "running" ]]; then
  echo "==> Shutting down VM $VMID cleanly (up to 5 minutes)"
  pve "qm shutdown $VMID --timeout 300"
fi
[[ "$(pve "qm status $VMID" | awk '{print $2}')" == "stopped" ]] || { echo "ERROR: VM $VMID isn't stopped; nothing else was changed" >&2; exit 1; }

for s in "${SLOTS[@]}"; do
  slot="${s%% *}"
  if grep -qE "^scsi${slot}:" <<<"$CFG"; then
    echo "==> Removing scsi${slot} from VM $VMID"
    pve "qm set $VMID --delete scsi${slot}"
  fi
done

echo "==> onboot=0, name $NEW_NAME"
pve "qm set $VMID --onboot 0 --name $NEW_NAME"

if [[ -n "$ADDR" ]]; then
  echo "==> Removing $ADDR from ${HOST}'s Terraform state"
  (cd "$TF_DIR" && terraform state rm "$ADDR")
fi

echo
echo "Done. VM $VMID is now $NEW_NAME, stopped, without its data disks."
echo "Next: just infra all-terraform $HOST apply 0 (check it creates a new VM), then apply 1,"
echo "then just infra truenas-attach-disks <new vmid>."
echo "Roll back: just infra truenas-roll-back $HOST $VMID 1"
