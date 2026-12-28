# Releasing

Each app under `apps/` is versioned and released on its own, from a git tag. CI builds the image and pushes it to Docker Hub. Deploying it is a separate change in `infra/`.

## Scheme

- **Semantic versioning, per app.** herald, watchman and operator each have their own version, starting at `1.0.0`.
- **Git tags:** `<app>/vX.Y.Z`, e.g. `herald/v1.0.1` or `watchman/v1.2.0`. Only plain `X.Y.Z` is accepted; pre-release tags such as `-rc.1` aren't.
- **Image tags:** each release pushes `X.Y.Z`, `X.Y`, `X` and `latest`. Deployments pin `X.Y.Z@sha256:…`, never the moving tags. Never publish any other tag scheme, because Renovate would compare it against the semver tags.
- **Images:** `allanelewis/homelab-herald`, `allanelewis/homelab-watchman` and `allanelewis/homelab-operator`.
- **What counts as major:** a breaking change to something consumers rely on, as listed in [contracts](contracts.md):
  - a renamed or removed metric, or label;
  - a breaking change to watchman's API (`openapi.json`) or to its config;
  - a change to operator's deployment env or its auth flow.

  New features are minor, and fixes are patch.
- **Not versioned:** `infra/`. A deploy is a commit.

## What CI does

Each app has a workflow, `.github/workflows/<app>.yml`.

- **On every PR or push to `main` that touches the app:** it runs the app's checks (listed in [development](development.md#checks)), and builds the image without pushing it.
- **On an `<app>/vX.Y.Z` tag:** it runs the same checks, then builds and pushes all four image tags.
  - The image carries OCI labels for source, revision and version.
  - herald declares no version of its own. The tag's version is stamped into the binary at build time (`-ldflags`).
  - watchman and operator declare theirs: watchman as `version` in `apps/watchman/build.gradle.kts`, operator as `version` in `apps/operator/Cargo.toml`. The workflow refuses a tag that doesn't match.

Pushing uses the repository secrets `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`, shared by every app. They're copied from Doppler (`homelab` / `prd`, same names). The token is a Docker Hub personal access token with Read, Write, Delete access; when it expires, publishing fails.

## Releasing a new version

1. **Bump the version** in the change itself, if the app declares one:
   - watchman: `version` in `apps/watchman/build.gradle.kts`.
   - operator: `apps/operator/Cargo.toml`, and `Cargo.lock` via `cargo update -p homelab-operator`.

   Merge the change to `main`, and let its checks pass.
2. **Tag `main` and push the tag:**

   ```bash
   git switch main && git pull
   git tag -a operator/v1.3.0 -m "operator 1.3.0: <what changed>"
   git push origin operator/v1.3.0
   ```

3. **Watch the workflow** in GitHub Actions. Once it's green, check Docker Hub for the new `X.Y.Z` tag.
4. **Deploy:**
   - Renovate opens a PR in `infra/` that bumps the pinned `X.Y.Z@sha256:…`.
   - Merge it, then switch the hosts that run the app:

     | App | Runs on |
     |---|---|
     | herald | every host |
     | watchman, operator | pollux |

   - A brand-new app, or an image that changes name, needs its first ref set in `infra/` by hand. Renovate takes over from there.

## Releasing across a contract

When watchman's API changes in a way operator must follow:

1. **Additive change:** release watchman first, with the new field or endpoint as a minor version. Then release operator using it.
2. **Breaking change:**
   - Add the new shape alongside the old one, and release that as a minor version.
   - Move operator over to the new shape, and release it.
   - Remove the old shape in watchman's next major release.

Deploy watchman before operator whenever both change. Never ship an operator that needs an API watchman doesn't yet serve.
