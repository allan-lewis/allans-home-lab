# Releasing

Each app under `apps/` is versioned and released on its own, from a git tag. CI builds the image and pushes it to Docker Hub. Deploying it is a separate change in `infra/`.

Today this covers herald and operator. The rebuilt watchman follows the same pattern after the restructure.

## Scheme

- **Semantic versioning, per app.** Each app has its own version.
- **Git tags:** `<app>/vX.Y.Z`, e.g. `herald/v1.0.0` or `watchman/v1.2.0`. Every app starts at `1.0.0`. Only plain `X.Y.Z` is accepted; pre-release tags such as `-rc.1` aren't.
- **Image tags:** each release pushes `X.Y.Z`, `X.Y`, `X` and `latest`. Deployments pin `X.Y.Z@sha256:…`, never the moving tags.
- **Image names:**
  - `allanelewis/homelab-watchman` keeps its Docker Hub name.
  - Herald and operator get new ones: `allanelewis/homelab-herald`, `allanelewis/homelab-operator`.
  - The old `homelab-metrics` and `homelab-dashboard` images are retired.
- **What counts as major:** a breaking change to what consumers rely on, as listed in [contracts.md](contracts.md):
  - watchman's API or config;
  - operator's deployment env or auth flow;
  - a renamed or removed metric, or label.
  
  New features are minor, and fixes are patch.
- **Not versioned:** `infra/` and `hardware/`. A deploy is a commit.

## How a release works

Each app has a workflow, `.github/workflows/<app>.yml`.

- **On every PR or push to `main` that touches the app:** it runs the app's checks and builds the image without pushing it.
  - **herald:** `gofmt`, `go vet`, `go test -race`, then `docker build`.
  - **operator:** `cargo fmt --check`, clippy on the server and on the WASM frontend, `cargo test --bin server`, then `docker build`.
- **On an `<app>/vX.Y.Z` tag:** it runs the same checks, then builds and pushes all four image tags. The image carries OCI labels for source, revision and version.
  - **herald** also stamps the version into the binary (`-ldflags`).
  - **operator** refuses a tag that doesn't match the `version` in `apps/operator/Cargo.toml`.

Pushing uses the repository secrets `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`, shared by every app. They're copied from Doppler (`homelab` / `prd`, same names). The token is a Docker Hub personal access token with Repo Read, Write, Delete access; when it expires, publishing fails.

## Releasing a new version

1. Merge the change to `main` and let its checks pass. For operator, bump `version` in `apps/operator/Cargo.toml` (and `Cargo.lock`, via `cargo update -p homelab-operator`) in that change.
2. Tag `main` and push the tag. For example, from an up-to-date `main`:

   ```bash
   git tag -a herald/v1.0.1 -m "herald 1.0.1: <what changed>"
   git push origin herald/v1.0.1
   ```

3. Watch the workflow run in GitHub Actions. Once it's green, check Docker Hub for the new `X.Y.Z` tag and note its digest.
4. **Deploy.**
   - After a first release, or a change of image name, update the image ref in `infra/` by hand.
   - After that, Renovate opens the bump PRs.
   - Then switch or converge the hosts that run the app. Hosts other than bellatrix and deneb need explicit approval.

## Moving off calendar versions

The old repositories used calendar tags (`v2026.12.7`). Renovate doesn't move an image ref from a calendar tag to a semver tag, or to a new image name, so each app's first semver ref is set by hand. After that, it bumps within semver as usual.

The old calendar tags have been deleted from Docker Hub, so every `allanelewis/*` tag is semver and `renovate.json` needs no rules to keep the two schemes apart. Don't publish calendar tags again: Renovate would sort `v2026.12.7` above `1.0.0`.
