#!/usr/bin/env bash
set -euo pipefail

INPUT="${1:-}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
NIXOS_GITOPS_DIR="${ROOT_DIR}/nixos"

cd "${NIXOS_GITOPS_DIR}"

if [[ -z "${INPUT}" ]]; then
  echo "==> Updating all flake inputs in nixos/flake.lock"
  nix flake update
else
  echo "==> Updating flake input '${INPUT}' in nixos/flake.lock"
  nix flake update "${INPUT}"
fi

echo
echo "==> flake.lock diff:"
git -C "${ROOT_DIR}" --no-pager diff -- nixos/flake.lock

echo
echo "==> Next steps: just all-inventory-build, then just nixos-check <host> for"
echo "    affected hosts, then just nixos-switch <host> one at a time, then commit."
