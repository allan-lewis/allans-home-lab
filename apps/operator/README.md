# operator

Operator is the homelab's web front end, where you act.

- **Anyone** gets a public status page at [allanshomelab.com](https://allanshomelab.com): a 28-day SLO and live health for each Gatus check tagged `slo_public="true"`.
- **After an Authentik login**, the private pages show:
  - an overview;
  - SLOs;
  - hosts, scrape targets and certificates;
  - firing alerts;
  - scheduled tasks;
  - NixOS generations.

The other two apps have their own roles: herald runs on each host and reports its state, and watchman gathers data and owns authorization.

## How it works

One Rust crate builds two binaries:

- **`homelab-operator`:** the frontend, written with Leptos in client-side rendering mode. `trunk` compiles it to WASM in `dist/`.
- **`server`:** an Axum server on port 3000. It:
  - serves `dist/`, with `index.html` as the fallback for client-side routes;
  - handles the Authentik OIDC login (`/auth/*`);
  - serves the JSON API under `/api`.

The public status page's data comes from watchman: the server passes `/api/public/slo-status` and `/api/public/live-status` straight through to it, and answers `502` if watchman can't be reached. Hosts, scrape targets, certificates, tasks and generations come from watchman too, forwarded with the user's token. Only alerts are still gathered by operator's server: it polls Prometheus and Alertmanager in the background and answers from an in-memory cache. That moves to watchman next.

| Routes | Access |
|---|---|
| `/api/public/slo-status`, `/api/public/live-status` | Public, forwarded to watchman |
| `/api/me` | Public |
| `/api/alerts` | Logged in (`require_login`), answered from operator's own cache |
| `/api/up`, `/api/hosts`, `/api/certificates`, `/api/tasks`, `/api/generations`, `/api/whoami` | Logged in, then forwarded to watchman with the user's Authentik token |

Sessions are stored in memory, so restarting the server logs everyone out.

### Tokens for watchman

- **At login:** operator also requests `offline_access`, and keeps Authentik's access and refresh tokens in the session. They never reach the browser.
- **On each private call to watchman:**
  - operator sends the access token as `Authorization: Bearer …`.
  - If the token has less than 30 seconds left, operator first refreshes it; Authentik's access tokens last 5 minutes.
  - If the refresh fails, the session ends and the browser gets `401`, the same as being logged out.
  - watchman's own `401` and `403` reach the browser unchanged.
- **Where it lives:** `src/server/auth.rs`. The token contract is in [docs/contracts.md](../../docs/contracts.md#authentication-tokens).

## Configuration

Every setting is required; the server exits at startup if any is missing.

| Variable | What it is |
|---|---|
| `HOMELAB_DASHBOARD_AUTHENTIK_ISSUER_URL` | OIDC issuer (Authentik application) |
| `HOMELAB_DASHBOARD_AUTHENTIK_CLIENT_ID` / `_CLIENT_SECRET` | OIDC client credentials |
| `HOMELAB_DASHBOARD_AUTHENTIK_REDIRECT_URI` | `…/auth/callback/authentik` on the host serving operator |
| `HOMELAB_DASHBOARD_AUTHENTIK_LOGOUT_URI`, `HOMELAB_DASHBOARD_POST_LOGOUT_REDIRECT_URI` | Read and logged, but not used yet: logout only clears the local session |
| `HOMELAB_DASHBOARD_PROMETHEUS_URL` | Prometheus base URL |
| `HOMELAB_DASHBOARD_ALERTMANAGER_URL` | Alertmanager base URL |
| `HOMELAB_DASHBOARD_WATCHMAN_URL` | watchman base URL, e.g. `http://localhost:9204`. `just operator server` and `just operator dev` default it to a local watchman. |

The `HOMELAB_DASHBOARD_*` names are kept from before the rename. Locally they come from Doppler (`homelab` / `prd`). In production they come from a sops-encrypted env file (see Deployment).

## Building and running locally

You need Rust with the `wasm32-unknown-unknown` target, `trunk` and Doppler. On bellatrix the `rust` NixOS module provides all of them.

```bash
just watchman dev      # in one shell: the API on port 9204
just operator dev      # in another, from the repo root: build the frontend, then run the server
just operator web      # rebuild the frontend only; a running server serves it straight away
just operator server   # run the server only (restart it after backend changes)
```

- **URL:** on bellatrix the server listens on port 3000. Open it through Traefik at [homelab-dev.nixos.allanshomelab.com](https://homelab-dev.nixos.allanshomelab.com), so the Authentik redirect matches.
- **Checks:** `just operator test` runs the server's tests. `just operator check` runs `cargo fmt --check` and clippy on both binaries.
- **Image:** `just operator image` builds the container locally.

The frontend only compiles for `wasm32`, so plain `cargo test` or `cargo build` without `--bin server` fails. Use the recipes.

## Deployment

- **Host:** pollux runs it as the `homelab-operator` container, from `infra/nixos/profiles/homelab-operator/`. Host port 8976 maps to the container's 3000.
- **Routing:** castor's Traefik routes `allanshomelab.com` to pollux:8976.
- **Config:** the env file is `homelab-operator.env` in that profile, encrypted with sops.
- **Monitoring:** castor's Gatus checks the page for `Dashboard` in its body, so the "Allan's Home Lab Dashboard" header text is part of that check.
- **Releasing:** see [docs/releasing.md](../../docs/releasing.md).

## Code layout

| Path | What's there |
|---|---|
| `src/main.rs`, `src/frontend/` | Leptos app: `app.rs` (auth state, routing), `pages/`, `components/`, and one data module per API (`alerts.rs`, `hosts.rs`, `slo.rs`, …) |
| `src/bin/server.rs`, `src/server/` | `mod.rs` (router, polling setup), `auth.rs` (OIDC), `metrics.rs` (Prometheus and Alertmanager queries), `cache.rs` (polling loops), `handlers.rs`, `models.rs`, `util.rs` |
| `index.html` | trunk entry point, and all of the CSS |
