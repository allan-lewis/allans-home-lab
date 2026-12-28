# watchman

watchman is the homelab's API. It gathers operations data and decides who may see it or act on it, and operator is its UI. It's one of three homelab apps:
- **herald** announces each host's state.
- **watchman** watches and gathers.
- **operator** is where you act.

The [architecture](../../docs/architecture.md#watchman-watch-and-gather) page describes where watchman is headed. The rebuild is tracked in [#786](https://github.com/allan-lewis/allans-home-lab/issues/786), one sub-issue per step. This README covers only what exists today.

## Status

watchman serves all the public status page's data, read from Prometheus: each public check's live state and its 28-day SLO. operator still serves everything behind the login. It isn't released or deployed yet.

## Endpoints

| Path | Response |
|---|---|
| `GET /api/public/health` | `{"status":"UP", ...}` while the app is healthy. |
| `GET /api/public/health/liveness`, `/api/public/health/readiness` | The liveness and readiness probes, for container health checks. |
| `GET /api/public/info` | Build info: `build.name`, `build.version`, `build.time`. |
| `GET /api/public/live-status` | The live state of every public Gatus check: `[{"key": "<gatus key>", "state": "healthy" \| "unstable" \| "down"}]`, sorted by key. Empty until the first refresh succeeds. |
| `GET /api/public/slo-status` | The 28-day SLO of every public Gatus check, sorted by name (see [SLO status](#slo-status)). Empty until the first refresh succeeds. |
| anything else | `404` |

Everything watchman serves lives under `/api`, and anything that needs no token lives under `/api/public`. Health and info are Spring Boot Actuator endpoints moved to `/api/public`, so `/actuator` serves nothing. Actuator's other endpoints (`env`, `beans`, …) stay unexposed.

### Live status

A public check is a Gatus endpoint labelled `slo_public="true"` (see [contracts](../../docs/contracts.md#gatus-slo-labels)). Every 30 seconds watchman runs two queries:
- `gatus_results_endpoint_success{slo_public="true"}` for each check's current result;
- `homelab_slo_1h` for its success ratio over the last hour.

It then answers from memory:

| State | When |
|---|---|
| `down` | The current result failed. |
| `unstable` | The current result passed, but the hourly ratio is below 1. |
| `healthy` | The current result passed, and the hour was clean (or has no data yet). |

If a refresh fails, watchman keeps serving the previous states and logs a warning.

### SLO status

Every 5 minutes, since the data only moves daily, watchman reads:
- the public checks and their `slo_*` labels, from `gatus_results_endpoint_success{slo_public="true"}`;
- each check's 28-day success ratio, from `homelab_slo_28d`;
- a daily success ratio for the last 28 days, from a range query over `gatus_results_total` with a one-day step.

Each entry looks like this:

```json
{
  "key": "sites-(allan's-home-lab)_authentik",
  "name": "Authentik",
  "group": "Sites (Allan's Home Lab)",
  "pct_28d": 0.99965,
  "daily": [{"date": "2026-12-01", "pct": 1.0}, …, {"date": "2026-12-28", "pct": 0.9993}],
  "slo_desc": "Identity provider",
  "slo_url": "https://authn.allanshomelab.com"
}
```

- `name` is `slo_name`, or the Gatus name if that's unset.
- `slo_desc` and `slo_url` are `null` when unset or empty.
- Ratios run from 0 to 1. `pct_28d`, or a day's `pct`, is `null` when Prometheus has no number for it.
- `daily` has one entry per UTC day, oldest first, ending today. It's empty if Prometheus has no daily series for the check.

A failed refresh keeps the previous data, as with live status.

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `9204` | Port to listen on, on all interfaces. |
| `PROMETHEUS_URL` | `https://prometheus.nixos.allanshomelab.com` | Prometheus base URL. |
| `WATCHMAN_PROMETHEUS_TIMEOUT` | `10s` | Connect and read timeout for each Prometheus query. |
| `WATCHMAN_LIVE_STATUS_REFRESH_INTERVAL` | `30s` | How often live status is refreshed. |
| `WATCHMAN_SLO_STATUS_REFRESH_INTERVAL` | `5m` | How often SLO status is refreshed. |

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
curl -s localhost:9204/api/public/live-status
curl -s localhost:9204/api/public/slo-status
```

Bellatrix's firewall allows 9204, so a dev server there is also reachable from other machines on the LAN, e.g. `curl -s http://bellatrix.ip.allanshomelab.com:9204/api/public/health`.

The image runs the jar on `gcr.io/distroless/java25-debian13:nonroot`, so it has no shell and runs as non-root.

## CI and releases

`.github/workflows/watchman.yml` runs `./gradlew check` and builds the image on every PR or push to `main` that touches `apps/watchman/`.

A `watchman/vX.Y.Z` tag on `main` publishes `allanelewis/homelab-watchman` with the tags `X.Y.Z`, `X.Y`, `X` and `latest`:
1. The workflow runs the same checks.
2. It refuses the tag unless it matches `version` in `build.gradle.kts`.
3. It builds the image with OCI source, revision and version labels, and pushes it.

To release, bump `version` in the change, merge it, then tag `main`:

```bash
git tag -a watchman/v1.0.0 -m "watchman 1.0.0: <what changed>"
git push origin watchman/v1.0.0
```

The first release (`1.0.0`) comes with the first real endpoint. The rest of the process is in [releasing](../../docs/releasing.md).

## Code layout

| Path | What's there |
|---|---|
| `build.gradle.kts` | Plugins (Spring Boot, Spotless), the version, dependencies (managed by the Spring Boot BOM), compiler flags |
| `src/main/java/com/allanshomelab/watchman/` | `WatchmanApplication`, the entry point, and `PollingConfig`, which turns on the background refreshes |
| `…/prometheus/` | `PrometheusClient` (instant and range queries over `RestClient`), its properties and config |
| `…/slo/` | The status page's data: `LiveStatusService` and `SloStatusService` (each refreshes and caches its view), `StatusPageController`, the response types, and `PublicChecks` helpers |
| `src/main/resources/application.yaml` | Port, graceful shutdown, which actuator endpoints are exposed and their `/api/public` base path, the Prometheus URL and its default |
| `src/test/java/com/allanshomelab/watchman/` | MockMvc tests for the exposed and hidden endpoints, the Prometheus URL default, `PrometheusClient` tests against a mock server, and the live-status and SLO rules against a mocked client and a fixed clock |
| `gradle/wrapper/` | The Gradle wrapper, pinned by version and checksum |
