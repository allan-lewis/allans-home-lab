#!/usr/bin/env bash
# Refresh a NixOS flake's lock file and show the diff.
#   flake-update.sh [input] [flake]
#     input  one flake input to update (default: all)
#     flake  "fleet" (nixos/flake.lock, every host) or "template"
#            (nixos/template/flake.lock, the VM template image); default fleet
set -euo pipefail

INPUT="${1:-}"
FLAKE="${2:-fleet}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
NIXOS_GITOPS_DIR="${ROOT_DIR}/nixos"

case "${FLAKE}" in
  fleet) FLAKE_DIR="${NIXOS_GITOPS_DIR}" ;;
  template) FLAKE_DIR="${NIXOS_GITOPS_DIR}/template" ;;
  *)
    echo "ERROR: flake must be 'fleet' or 'template', not '${FLAKE}'" >&2
    exit 1
    ;;
esac
LOCK="${FLAKE_DIR#"${ROOT_DIR}/"}/flake.lock"

cd "${FLAKE_DIR}"

if [[ -z "${INPUT}" ]]; then
  echo "==> Updating all flake inputs in ${LOCK}"
  nix flake update
else
  echo "==> Updating flake input '${INPUT}' in ${LOCK}"
  nix flake update "${INPUT}"
fi

echo
echo "==> ${LOCK} diff:"
git -C "${ROOT_DIR}" --no-pager diff -- "${LOCK}"

echo
if [[ "${FLAKE}" == "fleet" ]]; then
  echo "==> Next steps: just all-inventory-build, then just nixos-check <host> for"
  echo "    affected hosts, then just nixos-switch <host> one at a time, then commit."
else
  echo "==> Next steps: just nixos-vm-template to rebuild the template from it, then"
  echo "    commit. Keep it on the same nixpkgs revision as the fleet's flake.lock."
fi
