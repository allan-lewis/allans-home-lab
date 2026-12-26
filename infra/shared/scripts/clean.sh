#!/usr/bin/env bash
set -euo pipefail

# infra/ root: this script lives in infra/shared/scripts
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

rm -rf .build
rm -rf artifacts
rm -rf .iso-build
rm -rf .template-build-ubuntu
