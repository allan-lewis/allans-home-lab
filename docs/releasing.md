# Releasing

> **Stub.** Nothing is released from this repository yet. The first app to use this flow is `apps/herald/` in Phase 1, which is when this page gets the real steps.

## Scheme

- **Semantic versioning, per app.** Each app under `apps/` has its own version.
- **Git tags:** `<app>/vX.Y.Z`, e.g. `herald/v1.0.0` or `watchman/v1.2.0`. Every app starts at `1.0.0`.
- **Image tags:** plain `X.Y.Z`, plus `X.Y`, `X` and `latest`. `allanelewis/homelab-watchman` keeps its Docker Hub name. Herald and operator get new ones (`allanelewis/homelab-herald`, `allanelewis/homelab-operator`), and the old `homelab-metrics` and `homelab-dashboard` images are retired.
- **What counts as major:** a breaking change to what consumers rely on, as listed in [contracts.md](contracts.md):
  - watchman's API or config;
  - operator's deployment env or auth flow;
  - a renamed or removed metric.
- **Not versioned:** `infra/` and `hardware/`. For those, a deploy is a commit.

## Moving off calendar versions

The old repositories used calendar tags (`v2026.12.7`). Neither Renovate nor watchman will move an image ref from a calendar tag to a semver tag, so each app's first semver ref is set by hand. After that, both bots bump within semver as usual. Renovate has rules in `renovate.json` that keep the two schemes apart; they're removed once the old calendar tags are deleted from Docker Hub (Phase 4).
