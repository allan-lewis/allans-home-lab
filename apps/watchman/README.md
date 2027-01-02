# watchman

watchman is the homelab's API. It gathers operations data and decides who may see it or act on it, and operator is its UI. It's one of three homelab apps:
- **herald** announces each host's state.
- **watchman** watches and gathers.
- **operator** is where you act.

The [architecture](../../docs/architecture.md#watchman-watch-and-gather) page describes where watchman is headed. The rebuild is tracked in [#786](https://github.com/allan-lewis/allans-home-lab/issues/786), one sub-issue per step. This README covers only what exists today.

## Status

watchman serves all the public status page's data, read from Prometheus: each public check's live state and its 28-day SLO. Everything else requires an Authentik token: hosts, scrape targets, alerts, certificates, scheduled tasks, NixOS generations and `/api/whoami`. operator's server gathers no data of its own; it forwards every call here. It isn't released or deployed yet.

## Endpoints

| Path | Response |
|---|---|
| `GET /api/public/health` | `{"status":"UP", ...}` while the app is healthy. |
| `GET /api/public/health/liveness`, `/api/public/health/readiness` | The liveness and readiness probes, for container health checks. |
| `GET /api/public/info` | Build info: `build.name`, `build.version`, `build.time`. |
| `GET /api/public/live-status` | The live state of every public Gatus check: `[{"key": "<gatus key>", "state": "healthy" \| "unstable" \| "down"}]`, sorted by key. Empty until the first refresh succeeds. |
| `GET /api/public/slo-status` | The 28-day SLO of every public Gatus check, sorted by name (see [SLO status](#slo-status)). Empty until the first refresh succeeds. |
| `GET /api/hosts` | **Needs a token.** Every host Gatus pings (groups `Hosts (Local)` and `Hosts (Tailscale)`), by hostname: `[{"hostname", "persona", "ip_address", "public_ip", "status": "up" \| "down", "timestamp"}]`. See [Hosts](#hosts). |
| `GET /api/up` | **Needs a token.** Every Prometheus scrape target, by instance, job and target: `[{"instance", "job", "target", "timestamp", "up"}]`, from `up`. A missing `instance` or `job` label is `unknown`. |
| `GET /api/alerts` | **Needs a token.** Every firing Prometheus alert, with its Alertmanager silences: `[{"key", "alertname", "name", "rulegroup", "severity", "instance", "timestamp", "silenced", "silence_count", "longest_silence_remaining_seconds"}]`. See [Alerts](#alerts). |
| `GET /api/certificates` | **Needs a token.** TLS certificate expiry for every endpoint Gatus checks, soonest first: `[{"key", "name", "group", "instance", "target", "cert_expiry_seconds"}]`, from `gatus_results_certificate_expiration_seconds`. |
| `GET /api/tasks` | **Needs a token.** Every scheduled task's age against its allowance, by host then name: `[{"instance", "name", "age_ratio"}]`. `name` is the `task` label in title case (`dev_checkouts_sync` → `Dev Checkouts Sync`), and an `age_ratio` below 1 is on time. |
| `GET /api/generations` | **Needs a token.** Every NixOS host's booted and current system, by host, from herald's `nixos_system_info` (the newest series per host, via `timestamp()`): `[{"instance", "booted_is_current", "booted_generation", "current_generation", "booted_version", "current_version", "booted_system", "current_system"}]`. |
| `GET /api/public/openapi.json` | The OpenAPI 3.1 contract for every endpoint operator uses. The same document is checked in as `openapi.json`; see [Contract](#contract). |
| `GET /api/whoami` | **Needs a token.** Who the token says you are: `{"subject", "username", "name", "email", "groups"}`. |
| `GET /.well-known/oauth-protected-resource` | Standard OAuth metadata (RFC 9728), naming Authentik as the token issuer. Spring Security always serves it. |
| anything else | `404` under `/api/public`, otherwise `401` without a token |

Everything watchman serves lives under `/api`, and anything that needs no token lives under `/api/public`. Health and info are Spring Boot Actuator endpoints moved to `/api/public`, so `/actuator` serves nothing. Actuator's other endpoints (`env`, `beans`, …) stay unexposed.

### Contract

`openapi.json`, in this folder, is the operator↔watchman contract ([docs/contracts.md](../../docs/contracts.md#operator--watchman-api)). springdoc generates it from the controllers and response records; `openapi/OpenApiConfig` adds the token requirements and marks which fields may be `null`.
- **Required fields:** every field in a response record is always sent.
- **Nullable fields:** annotate the component with JSpecify's `@Nullable` (`org.jspecify.annotations.Nullable`) only if it may be `null`.
- **Keeping it current:** `OpenApiContractTests` fails the build when the checked-in file differs from what the code serves. After changing an endpoint or a response record, run `just openapi` and commit the regenerated file with the change.

### Authorization

watchman is a stateless API: no sessions, cookies or login routes. operator runs the Authentik login and sends the user's access token. Every request outside `/api/public/**` needs:
1. `Authorization: Bearer <token>`, where the token is an Authentik RS256 JWT. watchman checks its signature against the issuer's published keys (fetched on first use, so watchman starts even while Authentik is down), plus:
   - the issuer, which must be `WATCHMAN_AUTH_ISSUER_URI`;
   - the audience, which must include one of `WATCHMAN_AUTH_AUDIENCES`, meaning operator's client ID;
   - expiry.
2. The required group, `homelab-operators` by default, in the token's `groups` claim.

A missing or invalid token gets `401` with a `WWW-Authenticate: Bearer` challenge, and a valid token without the group gets `403`. The rules are in `auth/SecurityConfig`. New endpoints are covered automatically.

### Live status

A public check is a Gatus endpoint labelled `slo_public="true"` (see [contracts](../../docs/contracts.md#gatus-slo-labels)). Every 30 seconds watchman runs two queries:
- `gatus_results_endpoint_success{slo_public="true"}` for each check's current result;
- `last_over_time(homelab_slo_1h[10m])` for its success ratio over the last hour (see [Querying Prometheus](#querying-prometheus)).

It then answers from memory:

| State | When |
|---|---|
| `down` | The current result failed. |
| `unstable` | The current result passed, but the hourly ratio is below 1. |
| `healthy` | The current result passed, and the hour was clean (or has no data yet). |

If a refresh fails, watchman keeps serving the previous states and logs a warning. It does the same through a single empty result, so the public status page is never blank for one refresh.

### SLO status

Every 5 minutes, since the data only moves daily, watchman reads:
- the public checks and their `slo_*` labels, from `gatus_results_endpoint_success{slo_public="true"}`;
- each check's 28-day success ratio, from `last_over_time(homelab_slo_28d[10m])`;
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

### Hosts

Each host is a Gatus check in `Hosts (Local)` or `Hosts (Tailscale)`, and the check's name supplies the rest. For `Castor (Applications)`:
- **`hostname`** is the first word, lower-cased: `castor`.
- **`persona`** is the text in parentheses: `Applications`.
- **`ip_address`** is the host part of the host's first scrape target in `/api/up` order, e.g. `192.168.10.105`.
- **`public_ip`** is the `public_ip` label of herald's `homelab_public_ip_numeric` for that host.

A host checked in both groups keeps whichever result Prometheus returns last. Missing addresses are `""`.

### Alerts

- **What's firing:** Prometheus, from `ALERTS{alertstate="firing"}`.
- **What's silenced:** Alertmanager (`/api/v2/alerts` and `/api/v2/silences`). The two are matched by `alertname:name:rulegroup:instance`, with `unknown` standing in for a missing alert name.
- **Which silences count:** only active ones that haven't ended yet.
  - `silence_count` is how many there are.
  - `longest_silence_remaining_seconds` is the time left on the longest, or `null` if there are none.
- **Order:** severity, then rule group, alert name, name and instance.
- **Unreadable silences:** if an active silence's end time can't be read, the refresh fails and the previous alerts stay.

### Refreshing

Every view is a `CachedView`. It's fetched in the background, served from memory, and keeps its previous data if a refresh fails. Live status and SLO status also keep it through a single empty result. Hosts, scrape targets, alerts, certificates, tasks and generations refresh every 30 seconds, like live status. Values that aren't numbers (`NaN`, infinities) are served as `null`.

### Querying Prometheus

Every instant query is sent with `lookback_delta=1m`, rather than Prometheus's default of 5 minutes. Some series stop without being marked stale: a renamed target, or herald's `nixos_system_info` after a castor reboot or switch, because Prometheus restarted with it. With the default, those series would stay in results for 5 minutes, as duplicate or ghost rows. One minute is four 15-second scrapes.

Because of that lookback:
- **Anything watchman reads must update at least once a minute.** The `homelab.slo` recording rules run every 5 minutes, so watchman reads them with `last_over_time(…[10m])`, which spans two runs. That also covers the second or so of each run when the old sample has left the window and the new one isn't written yet.
- **Generations also keep only the newest series per host,** from `timestamp(nixos_system_info)`. A castor switch restarts Prometheus within seconds while changing herald's labels, so the old series is still inside even a 1-minute window.

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `9204` | Port to listen on, on all interfaces. |
| `WATCHMAN_AUTH_ISSUER_URI` | required | Authentik issuer of operator's application, e.g. `https://authn.allanshomelab.com/application/o/<app>/`. |
| `WATCHMAN_AUTH_AUDIENCES` | required | Accepted token audiences: operator's Authentik client ID (comma-separated if more than one). |
| `WATCHMAN_AUTH_REQUIRED_GROUP` | `homelab-operators` | The Authentik group every non-public call needs. |
| `PROMETHEUS_URL` | `https://prometheus.nixos.allanshomelab.com` | Prometheus base URL. |
| `ALERTMANAGER_URL` | `https://alertmanager.nixos.allanshomelab.com` | Alertmanager base URL. |
| `WATCHMAN_ALERTMANAGER_TIMEOUT` | `10s` | Connect and read timeout for each Alertmanager request. |
| `WATCHMAN_PROMETHEUS_TIMEOUT` | `10s` | Connect and read timeout for each Prometheus query. |
| `WATCHMAN_PROMETHEUS_LOOKBACK_DELTA` | `1m` | How far back instant queries look for a series' latest sample (see [Querying Prometheus](#querying-prometheus)). |
| `WATCHMAN_LIVE_STATUS_REFRESH_INTERVAL` | `30s` | How often live status is refreshed. |
| `WATCHMAN_SLO_STATUS_REFRESH_INTERVAL` | `5m` | How often SLO status is refreshed. |
| `WATCHMAN_ALERTS_REFRESH_INTERVAL`, `WATCHMAN_HOSTS_REFRESH_INTERVAL`, `WATCHMAN_SCRAPE_TARGETS_REFRESH_INTERVAL`, `WATCHMAN_CERTIFICATES_REFRESH_INTERVAL`, `WATCHMAN_TASKS_REFRESH_INTERVAL`, `WATCHMAN_GENERATIONS_REFRESH_INTERVAL` | `30s` | How often each of those views is refreshed. |

watchman refuses to start if the issuer or audiences are missing, or if the group is blank.

## Build and run locally

You need JDK 25 and Docker. On bellatrix the `java` NixOS module provides JDK 25. Gradle comes from the wrapper (`./gradlew`), which downloads a pinned, checksum-verified Gradle on first use. Run recipes from this folder (`just <recipe>`), or from the repository root (`just watchman <recipe>`).

```bash
just dev          # run on port 9204, accepting tokens from operator's dev Authentik app
just test         # the tests
just check        # formatting (Spotless), compile with -Werror, and the tests
just fmt          # reformat Java and Gradle files
just openapi      # regenerate openapi.json after changing the API
just build        # executable jar under build/libs/
just image        # container image homelab-watchman:dev
```

`just dev` reads the dev app's issuer and client ID from Doppler (`homelab` / `prd`: only those two values, not operator's secret), unless `WATCHMAN_AUTH_*` are already set.

Then:

```bash
curl -s localhost:9204/api/public/health
curl -s localhost:9204/api/public/info
curl -s localhost:9204/api/public/live-status
curl -s localhost:9204/api/public/slo-status
curl -s -H "Authorization: Bearer $TOKEN" localhost:9204/api/whoami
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
| `…/auth/` | `SecurityConfig` (the access rules, the token decoder and its validators), `AuthProperties`, and `WhoAmIController` |
| `…/openapi/` | `OpenApiConfig`: the document's title, bearer scheme, per-path security, and required and nullable fields |
| `…/cache/` | `CachedView`, the background-refreshed, in-memory view every service uses, and `DataSourceException`, the failure it tolerates |
| `…/alertmanager/` | `AlertmanagerClient` (alerts and silences over `RestClient`), its properties and config |
| `…/alerts/`, `…/hosts/`, `…/certificates/`, `…/tasks/`, `…/nixos/` | One service, controller and response type each |
| `…/slo/` | The status page's data: `LiveStatusService` and `SloStatusService` (each refreshes and caches its view), `StatusPageController`, the response types, and `PublicChecks` helpers |
| `src/main/resources/application.yaml` | Port, graceful shutdown, which actuator endpoints are exposed and their `/api/public` base path, the Prometheus URL and its default |
| `src/test/java/com/allanshomelab/watchman/` | MockMvc tests for the exposed and hidden endpoints, the Prometheus URL default, `PrometheusClient` tests against a mock server, the live-status and SLO rules against a mocked client and a fixed clock, access rules (`AccessTests`), and real RS256 tokens through watchman's validator (`TokenValidationTests`) |
| `gradle/wrapper/` | The Gradle wrapper, pinned by version and checksum |
