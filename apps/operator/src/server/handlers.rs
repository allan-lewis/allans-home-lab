use axum::{
    Json,
    extract::State,
    http::{StatusCode, header},
    response::{IntoResponse, Response},
};
use tower_sessions::Session;

use super::{
    AppState,
    models::{
        CertificateExpiry, FiringAlert, HomelabTask, HostState, HostStatus, HostUpStatus,
        NixosGeneration, User,
    },
    util::{ip_address_for_host, persona_from_name, public_ip_for_host},
};

pub async fn public_slo_status(State(state): State<AppState>) -> Response {
    forward_to_watchman(&state, "/api/public/slo-status").await
}

pub async fn public_live_status(State(state): State<AppState>) -> Response {
    forward_to_watchman(&state, "/api/public/live-status").await
}

/// Passes a public GET through to watchman and returns its JSON as-is. If
/// watchman can't be reached or doesn't answer 2xx, the browser gets a 502;
/// the status page treats a failed fetch as no data.
async fn forward_to_watchman(state: &AppState, path: &str) -> Response {
    let url = format!("{}{path}", state.config.watchman.url.trim_end_matches('/'));

    let result = async {
        let response = state.http_client.get(&url).send().await?;
        let response = response.error_for_status()?;
        response.bytes().await
    }
    .await;

    match result {
        Ok(body) => ([(header::CONTENT_TYPE, "application/json")], body).into_response(),
        Err(error) => {
            tracing::warn!(%url, %error, "watchman request failed");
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
