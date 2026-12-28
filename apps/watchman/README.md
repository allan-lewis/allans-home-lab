# watchman

watchman is the homelab's API. It gathers operations data and decides who may see it or act on it, and operator is its UI. It's one of three homelab apps:
- **herald** announces each host's state.
- **watchman** watches and gathers.
- **operator** is where you act.

The [architecture](../../docs/architecture.md#watchman-watch-and-gather) page describes where watchman is headed. The rebuild is tracked in [#786](https://github.com/allan-lewis/allans-home-lab/issues/786), one sub-issue per step. This README covers only what exists today.

## Status

watchman is a Spring Boot skeleton: it starts, serves health and build info, and has its build, tests, image and CI in place. It isn't released or deployed yet.

## Endpoints

| Path | Response |
|---|---|
| `GET /api/public/health` | `{"status":"UP", ...}` while the app is healthy. |
| `GET /api/public/health/liveness`, `/api/public/health/readiness` | The liveness and readiness probes, for container health checks. |
| `GET /api/public/info` | Build info: `build.name`, `build.version`, `build.time`. |
| anything else | `404` |

Everything watchman serves lives under `/api`, and anything that needs no token lives under `/api/public`. Health and info are Spring Boot Actuator endpoints moved to `/api/public`, so `/actuator` serves nothing. Actuator's other endpoints (`env`, `beans`, …) stay unexposed.

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `9204` | Port to listen on, on all interfaces. |

## Build and run locally

You need JDK 25 and Docker. On bellatrix the `java` NixOS module provides JDK 25. Gradle comes from the wrapper (`./gradlew`), which downloads a pinned, checksum-verified Gradle on first use. Run recipes from this folder (`just <recipe>`), or from the repository root (`just watchman <recipe>`).

```bash
just dev          # run on port 9204
just test         # the tests
just check        # formatting (Spotless), compile with -Werror, and the tests
just fmt          # reformat Java and Gradle files
just build        # executable jar under build/libs/
just image        # container image homelab-watchman:dev
```

Then:

```bash
curl -s localhost:9204/api/public/health
curl -s localhost:9204/api/public/info
```

Bellatrix's firewall allows 9204, so a dev server there is also reachable from other machines on the LAN, e.g. `curl -s http://bellatrix.ip.allanshomelab.com:9204/api/public/health`.

The image runs the jar on `gcr.io/distroless/java25-debian13:nonroot`, so it has no shell and runs as non-root.

## CI and releases

`.github/workflows/watchman.yml` runs `./gradlew check` and builds the image on every PR or push to `main` that touches `apps/watchman/`. Publishing on `watchman/vX.Y.Z` tags comes with [#788](https://github.com/allan-lewis/allans-home-lab/issues/788). The version is `version` in `build.gradle.kts`, and a release tag must match it. See [releasing](../../docs/releasing.md).

## Code layout

| Path | What's there |
|---|---|
| `build.gradle.kts` | Plugins (Spring Boot, Spotless), the version, dependencies (managed by the Spring Boot BOM), compiler flags |
| `src/main/java/com/allanshomelab/watchman/` | `WatchmanApplication`, the entry point |
| `src/main/resources/application.yaml` | Port, graceful shutdown, which actuator endpoints are exposed and their `/api/public` base path |
| `src/test/java/com/allanshomelab/watchman/` | MockMvc tests for the exposed and hidden endpoints |
| `gradle/wrapper/` | The Gradle wrapper, pinned by version and checksum |
