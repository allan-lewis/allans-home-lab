use axum::{
    Json,
    extract::State,
    http::{StatusCode, header},
    response::{IntoResponse, Response},
};
use tower_sessions::Session;

use super::{
    AppState, auth,
    models::{
        CertificateExpiry, FiringAlert, HomelabTask, HostState, HostStatus, HostUpStatus,
        NixosGeneration, User,
    },
    util::{ip_address_for_host, persona_from_name, public_ip_for_host},
};

pub async fn public_slo_status(State(state): State<AppState>) -> Response {
    forward_to_watchman(&state, "/api/public/slo-status", None).await
}

pub async fn public_live_status(State(state): State<AppState>) -> Response {
    forward_to_watchman(&state, "/api/public/live-status", None).await
}

/// Who watchman says the logged-in user is, from their Authentik token.
pub async fn whoami(State(state): State<AppState>, session: Session) -> Response {
    forward_with_token(&state, &session, "/api/whoami").await
}

/// Forwards a private GET to watchman with the session's access token,
/// refreshing it first if needed. No usable token means `401`.
async fn forward_with_token(state: &AppState, session: &Session, path: &str) -> Response {
    match auth::access_token(state, session).await {
        Ok(token) => forward_to_watchman(state, path, Some(&token)).await,
        Err(status) => status.into_response(),
    }
}

/// Passes a GET through to watchman, with a bearer token if given, and
/// returns its JSON as-is. watchman's `401` and `403` reach the browser
/// unchanged. Anything else that isn't 2xx, or no answer at all, is a `502`,
/// which the pages treat as no data.
async fn forward_to_watchman(state: &AppState, path: &str, token: Option<&str>) -> Response {
    let url = format!("{}{path}", state.config.watchman.url.trim_end_matches('/'));

    let mut request = state.http_client.get(&url);
    if let Some(token) = token {
        request = request.bearer_auth(token);
    }

    let response = match request.send().await {
        Ok(response) => response,
        Err(error) => {
            tracing::warn!(%url, %error, "watchman request failed");
            return StatusCode::BAD_GATEWAY.into_response();
        }
    };

    let status = response.status();
    if status == StatusCode::UNAUTHORIZED || status == StatusCode::FORBIDDEN {
        tracing::warn!(%url, %status, "watchman refused the request");
        return status.into_response();
    }
    if !status.is_success() {
        tracing::warn!(%url, %status, "watchman returned an error");
        return StatusCode::BAD_GATEWAY.into_response();
    }

    match response.bytes().await {
        Ok(body) => ([(header::CONTENT_TYPE, "application/json")], body).into_response(),
        Err(error) => {
            tracing::warn!(%url, %error, "failed to read watchman's response");
            StatusCode::BAD_GATEWAY.into_response()
        }
    }
}

pub async fn me(session: Session) -> Json<Option<User>> {
    // An unreadable session counts as logged out rather than a panic.
    let user: Option<User> = session.get("user").await.unwrap_or_else(|error| {
        tracing::warn!(%error, "failed to read user from session");
        None
    });

    Json(user)
}

pub async fn hosts(State(state): State<AppState>) -> Json<Vec<HostStatus>> {
    let gatus_statuses = state.gatus_host_cache.read().await;
    let up_statuses = state.host_up_cache.read().await;
    let public_ip_statuses = state.public_ip_cache.read().await;

    let mut hosts = gatus_statuses
        .iter()
        .map(|status| HostStatus {
            hostname: status.instance.clone(),
            persona: persona_from_name(&status.name),
            ip_address: ip_address_for_host(&status.instance, &up_statuses),
            public_ip: public_ip_for_host(&status.instance, &public_ip_statuses),
            status: if status.up {
                HostState::Up
            } else {
                HostState::Down
            },
            timestamp: status.timestamp,
        })
        .collect::<Vec<_>>();

    hosts.sort_by(|a, b| a.hostname.cmp(&b.hostname));

    Json(hosts)
}

pub async fn prometheus_up(State(state): State<AppState>) -> Json<Vec<HostUpStatus>> {
    let statuses = state.host_up_cache.read().await.clone();
    Json(statuses)
}

pub async fn alerts(State(state): State<AppState>) -> Json<Vec<FiringAlert>> {
    let alerts = state.firing_alerts_cache.read().await.clone();
    Json(alerts)
}

pub async fn certificates(State(state): State<AppState>) -> Json<Vec<CertificateExpiry>> {
    let certificates = state.certificate_expiry_cache.read().await.clone();
    Json(certificates)
}

pub async fn tasks(State(state): State<AppState>) -> Json<Vec<HomelabTask>> {
    let tasks = state.homelab_tasks_cache.read().await.clone();
    Json(tasks)
}

pub async fn generations(State(state): State<AppState>) -> Json<Vec<NixosGeneration>> {
    let generations = state.nixos_generations_cache.read().await.clone();
    Json(generations)
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::{Router, http::HeaderMap, routing::get};

    /// A stand-in watchman: `/echo` returns the Authorization header it got,
    /// `/forbidden` and `/unauthorized` refuse, and `/broken` fails.
    async fn fake_watchman() -> String {
        let app = Router::new()
            .route(
                "/echo",
                get(|headers: HeaderMap| async move {
                    let auth = headers
                        .get("authorization")
                        .and_then(|value| value.to_str().ok())
                        .unwrap_or("none")
                        .to_string();
                    format!(r#"{{"authorization":"{auth}"}}"#)
                }),
            )
            .route("/forbidden", get(|| async { StatusCode::FORBIDDEN }))
            .route("/unauthorized", get(|| async { StatusCode::UNAUTHORIZED }))
            .route(
                "/broken",
                get(|| async { StatusCode::INTERNAL_SERVER_ERROR }),
            );
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        url
    }

    async fn call(path: &str, token: Option<&str>) -> (StatusCode, String) {
        let state = super::super::tests::test_state_with_watchman(&fake_watchman().await);
        let response = forward_to_watchman(&state, path, token).await;
        let status = response.status();
        let body = axum::body::to_bytes(response.into_body(), usize::MAX)
            .await
            .unwrap();
        (status, String::from_utf8_lossy(&body).into_owned())
    }

    #[tokio::test]
    async fn sends_the_token_as_a_bearer() {
        assert_eq!(
            call("/echo", Some("abc.def.ghi")).await,
            (
                StatusCode::OK,
                r#"{"authorization":"Bearer abc.def.ghi"}"#.to_string()
            )
        );
    }

    #[tokio::test]
    async fn sends_no_authorization_without_a_token() {
        assert_eq!(
            call("/echo", None).await,
            (StatusCode::OK, r#"{"authorization":"none"}"#.to_string())
        );
    }

    #[tokio::test]
    async fn passes_watchman_refusals_through() {
        assert_eq!(
            call("/unauthorized", Some("t")).await.0,
            StatusCode::UNAUTHORIZED
        );
        assert_eq!(call("/forbidden", Some("t")).await.0, StatusCode::FORBIDDEN);
    }

    #[tokio::test]
    async fn other_watchman_errors_are_a_bad_gateway() {
        assert_eq!(call("/broken", Some("t")).await.0, StatusCode::BAD_GATEWAY);
    }
}
