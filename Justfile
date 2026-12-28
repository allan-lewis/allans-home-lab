# Root justfile: each project keeps its own recipes in its own Justfile,
# loaded here as a module. Run `just --list --list-submodules` to see them all.
#
#   just infra nixos-switch deneb
#   just herald test
#   just operator dev
#   just watchman dev

mod infra
mod herald 'apps/herald'
mod operator 'apps/operator'
mod watchman 'apps/watchman'

# List every recipe in every module
default:
  @just --list --list-submodules
