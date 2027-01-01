#!/usr/bin/env bash
# Shared by scripts that work on one host's Terraform state outside a plain
# apply/destroy (e.g. appliance/scripts/set-aside.sh and roll-back.sh).
# It mirrors provision.sh's setup: the same environment, backend and variables.
#
# Source it from the infra/ directory, then:
#   tf_host_init <host>      init the host's root module against its own state
#   tf_host_vm_address       the host's VM resource address in that state
#   tf_vars                  array of the -var arguments plan/import need

TF_DIR="shared/terraform/roots/host_provisioning"

tf_host_init() {
  local host="$1"

  : "${PVE_ACCESS_HOST:?Missing PVE_ACCESS_HOST}"
  : "${PM_TOKEN_ID:?Missing PM_TOKEN_ID}"
  : "${PM_TOKEN_SECRET:?Missing PM_TOKEN_SECRET}"
  : "${TF_VAR_PROXMOX_VM_PUBLIC_KEY:?Missing TF_VAR_PROXMOX_VM_PUBLIC_KEY}"

  export TF_VAR_pve_access_host="${PVE_ACCESS_HOST}"
  export TF_VAR_pm_token_id="${PM_TOKEN_ID}"
  export TF_VAR_pm_token_secret="${PM_TOKEN_SECRET}"
  export TF_VAR_proxmox_vm_public_key="${TF_VAR_PROXMOX_VM_PUBLIC_KEY}"

  local host_json="$PWD/.build/inventory/terraform/${host}.json"
  [[ -f "$host_json" ]] || { echo "ERROR: host JSON not found: $host_json (run all-inventory-build)" >&2; return 1; }

  local os
  os="$(jq -r --arg h "$host" '.hosts[$h].variant' "$host_json")"
  local template
  case "$os" in
    ubuntu) template="$PWD/linux/ubuntu/spec/vm-template-stable.json" ;;
    arch) template="$PWD/linux/arch/spec/vm-template-stable.json" ;;
    haos) template="$PWD/appliance/haos/spec/vm-template-stable.json" ;;
    truenas) template="$PWD/appliance/truenas/spec/vm-template-stable.json" ;;
    nixos) template="$PWD/nixos/spec/vm-template-stable.json" ;;
    *) echo "ERROR: unsupported OS: $os" >&2; return 1 ;;
  esac
  template="$(realpath "$template")"

  local agent=false
  [[ "$os" == "nixos" || "$os" == "arch" ]] && agent=true

  tf_vars=(
    -var="agent_enabled=${agent}"
    -var="hosts_json_path=${host_json}"
    -var="template_manifest_path=${template}"
  )

  (cd "$TF_DIR" && terraform init -reconfigure -input=false -upgrade=false \
    -backend-config="bucket=gitops-homelab-orchestrator-tf" \
    -backend-config="key=hosts/${os}/${host}/terraform.tfstate" \
    -backend-config="region=us-east-1" >/dev/null)
}

# The one VM resource in the host's state, or nothing if it has none.
tf_host_vm_address() {
  (cd "$TF_DIR" && terraform state list 2>/dev/null) | grep 'proxmox_virtual_environment_vm\.' || true
}
