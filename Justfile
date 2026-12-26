# Root justfile: each project keeps its own recipes in its own Justfile,
# loaded here as a module. Run `just --list --list-submodules` to see them all.
#
#   just infra nixos-switch deneb
#   just hardware hw-render
#   just herald test

mod infra
mod hardware
mod herald 'apps/herald'

# List every recipe in every module
default:
  @just --list --list-submodules
