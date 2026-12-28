mod auth;
mod cache;
mod config;
mod handlers;
mod metrics;
mod models;
mod util;

use axum::{Router, routing::get};
use axum::{
    body::Body,
    http::{Request, StatusCode},
    middleware,
    response::Response,
};
use cache::{start_firing_alerts_polling, start_polling};
use config::AppConfig;
use metrics::{
    fetch_certificate_expiries, fetch_gatus_hosts, fetch_homelab_tasks, fetch_nixos_generations,
    fetch_prometheus_up, fetch_public_ips,
};
use models::{
    CertificateExpiry, FiringAlert, GatusHostStatus, HomelabTask, HostUpStatus, NixosGeneration,
    PublicIpStatus,
};
use std::sync::Arc;
use std::time::Duration as StdDuration;
use tokio::sync::RwLock;
use tower_http::services::{ServeDir, ServeFile};
use tower_http::trace::TraceLayer;
use tower_sessions::Session;
use tower_sessions::{MemoryStore, SessionManagerLayer};
use tracing::{Level, info};
use tracing_subscriber::EnvFilter;

#[derive(Clone)]
struct AppState {
    config: AppConfig,
    /// For requests to watchman.
    http_client: reqwest::Client,
    certificate_expiry_cache: Arc<RwLock<Vec<CertificateExpiry>>>,
    firing_alerts_cache: Arc<RwLock<Vec<FiringAlert>>>,
    host_up_cache: Arc<RwLock<Vec<HostUpStatus>>>,
    gatus_host_cache: Arc<RwLock<Vec<GatusHostStatus>>>,
    homelab_tasks_cache: Arc<RwLock<Vec<HomelabTask>>>,
    nixos_generations_cache: Arc<RwLock<Vec<NixosGeneration>>>,
    public_ip_cache: Arc<RwLock<Vec<PublicIpStatus>>>,
}

async fn require_login(
    session: Session,
    request: Request<Body>,
    next: middleware::Next,
) -> Result<Response, StatusCode> {
    let user: Option<models::User> = session
        .get("user")
        .await
        .map_err(|_| StatusCode::INTERNAL_SERVER_ERROR)?;

    if user.is_none() {
        return Err(StatusCode::UNAUTHORIZED);
    }

    Ok(next.run(request).await)
}

fn sanitized_uri(uri: &axum::http::Uri) -> String {
    uri.path().to_string()
}

fn router(state: AppState) -> Router {
    let session_store = MemoryStore::default();
    let session_layer = SessionManagerLayer::new(session_store).with_secure(true);

    let api_routes = Router::new()
        .route("/api/up", get(handlers::prometheus_up))
        .route("/api/hosts", get(handlers::hosts))
        .route("/api/alerts", get(handlers::alerts))
        .route("/api/certificates", get(handlers::certificates))
        .route("/api/tasks", get(handlers::tasks))
        .route("/api/generations", get(handlers::generations))
        .route("/api/whoami", get(handlers::whoami))
        .route_layer(middleware::from_fn(require_login));

    Router::new()
        .route("/auth/login", get(auth::login))
        .route("/auth/callback/authentik", get(auth::auth_callback))
        .route("/auth/logout", get(auth::logout))
        .route("/api/me", get(handlers::me))
        .route("/api/public/slo-status", get(handlers::public_slo_status))
        .route("/api/public/live-status", get(handlers::public_live_status))
        .merge(api_routes)
        .fallback_service(ServeDir::new("dist").fallback(ServeFile::new("dist/index.html")))
        .with_state(state)
        .layer(session_layer)
        .layer(
            TraceLayer::new_for_http()
                .make_span_with(|request: &axum::http::Request<_>| {
                    tracing::span!(
                        Level::INFO,
                        "http_request",
                        method = %request.method(),
                        uri = %sanitized_uri(request.uri()),
                    )
                })
                .on_response(
                    |response: &axum::http::Response<_>,
                     latency: StdDuration,
                     _span: &tracing::Span| {
                        info!(
                            status = response.status().as_u16(),
                            latency_ms = latency.as_millis(),
                            "request completed"
                        );
                    },
                ),
        )
}

fn init_tracing() {
    let filter = EnvFilter::try_from_default_env()
        .unwrap_or_else(|_| EnvFilter::new("server=info,tower_http=info"));

    tracing_subscriber::fmt().with_env_filter(filter).init();
}

pub async fn run() {
    init_tracing();

    let config = AppConfig::from_env();

    info!(
        issuer_url = %config.auth.issuer_url,
        redirect_uri = %config.auth.redirect_uri,
        logout_uri = %config.auth.logout_uri,
        post_logout_redirect_uri = %config.auth.post_logout_redirect_uri,
        client_id = config::redacted(&config.auth.client_id),
        client_secret = config::redacted(&config.auth.client_secret),
        prometheus_url = %config.prometheus.url,
        alertmanager_url = %config.alertmanager.url,
        watchman_url = %config.watchman.url,
        "loaded server config"
    );

    let certificate_expiry_cache = Arc::new(RwLock::new(Vec::<CertificateExpiry>::new()));
    let firing_alerts_cache = Arc::new(RwLock::new(Vec::<FiringAlert>::new()));
    let host_up_cache = Arc::new(RwLock::new(Vec::<HostUpStatus>::new()));
    let gatus_host_cache = Arc::new(RwLock::new(Vec::<GatusHostStatus>::new()));
    let homelab_tasks_cache = Arc::new(RwLock::new(Vec::<HomelabTask>::new()));
    let nixos_generations_cache = Arc::new(RwLock::new(Vec::<NixosGeneration>::new()));
    let public_ip_cache = Arc::new(RwLock::new(Vec::<PublicIpStatus>::new()));

    start_polling(
        "public_ips",
        config.prometheus.url.clone(),
        public_ip_cache.clone(),
        fetch_public_ips,
    );

    start_polling(
        "certificate_expiry",
        config.prometheus.url.clone(),
        certificate_expiry_cache.clone(),
        fetch_certificate_expiries,
    );

    start_polling(
        "prometheus_up",
        config.prometheus.url.clone(),
        host_up_cache.clone(),
        fetch_prometheus_up,
    );

    start_polling(
        "gatus_hosts",
        config.prometheus.url.clone(),
        gatus_host_cache.clone(),
        fetch_gatus_hosts,
    );

    start_firing_alerts_polling(
        config.prometheus.url.clone(),
        config.alertmanager.url.clone(),
        firing_alerts_cache.clone(),
    );

    start_polling(
        "homelab_tasks",
        config.prometheus.url.clone(),
        homelab_tasks_cache.clone(),
        fetch_homelab_tasks,
    );

    start_polling(
        "nixos_generations",
        config.prometheus.url.clone(),
        nixos_generations_cache.clone(),
        fetch_nixos_generations,
    );

    let http_client = reqwest::Client::builder()
        .timeout(StdDuration::from_secs(5))
        .build()
        .expect("failed to build the HTTP client");

    let state = AppState {
        config,
        http_client,
        certificate_expiry_cache,
        firing_alerts_cache,
        host_up_cache,
        gatus_host_cache,
        homelab_tasks_cache,
        nixos_generations_cache,
        public_ip_cache,
    };

    let app = router(state);

    let listener = tokio::net::TcpListener::bind("0.0.0.0:3000")
        .await
        .expect("failed to bind to port 3000");

    info!("listening on http://0.0.0.0:3000");

    axum::serve(listener, app).await.expect("server failed");
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::http::StatusCode;
    use tower::ServiceExt;

    fn test_state() -> AppState {
        test_state_with_watchman("http://127.0.0.1:1")
    }

    pub(super) fn test_state_with_watchman(watchman_url: &str) -> AppState {
        let auth = config::AuthConfig {
            client_id: "test".to_string(),
            client_secret: "test".to_string(),
            issuer_url: "https://auth.example.test/".to_string(),
            redirect_uri: "https://operator.example.test/auth/callback/authentik".to_string(),
            logout_uri: "https://auth.example.test/logout".to_string(),
            post_logout_redirect_uri: "https://operator.example.test/".to_string(),
        };
        AppState {
            config: AppConfig {
                auth,
                prometheus: config::PrometheusConfig {
                    url: "http://prometheus.example.test".to_string(),
                },
                alertmanager: config::AlertmanagerConfig {
                    url: "http://alertmanager.example.test".to_string(),
                },
                watchman: config::WatchmanConfig {
                    url: watchman_url.to_string(),
                },
            },
            http_client: reqwest::Client::new(),
            certificate_expiry_cache: Default::default(),
            firing_alerts_cache: Default::default(),
            host_up_cache: Default::default(),
            gatus_host_cache: Default::default(),
            homelab_tasks_cache: Default::default(),
            nixos_generations_cache: Default::default(),
            public_ip_cache: Default::default(),
        }
    }

    async fn get(path: &str) -> (StatusCode, String) {
        get_with(test_state(), path).await
    }

    async fn get_with(state: AppState, path: &str) -> (StatusCode, String) {
        let response = router(state)
            .oneshot(Request::get(path).body(Body::empty()).unwrap())
            .await
            .unwrap();
        let status = response.status();
        let body = axum::body::to_bytes(response.into_body(), usize::MAX)
            .await
            .unwrap();
        (status, String::from_utf8_lossy(&body).into_owned())
    }

    #[tokio::test]
    async fn private_api_routes_need_a_login() {
        for path in [
            "/api/up",
            "/api/hosts",
            "/api/alerts",
            "/api/certificates",
            "/api/tasks",
            "/api/generations",
            "/api/whoami",
        ] {
            assert_eq!(get(path).await.0, StatusCode::UNAUTHORIZED, "{path}");
        }
    }

    /// A stand-in watchman on a random local port, answering each public
    /// path with a body that names it.
    async fn fake_watchman() -> String {
        let app = Router::new()
            .route(
                "/api/public/slo-status",
                axum::routing::get(|| async { r#"[{"from":"slo"}]"# }),
            )
            .route(
                "/api/public/live-status",
                axum::routing::get(|| async { r#"[{"from":"live"}]"# }),
            );
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        tokio::spawn(async move { axum::serve(listener, app).await.unwrap() });
        url
    }

    #[tokio::test]
    async fn public_routes_are_open_and_come_from_watchman() {
        let watchman = fake_watchman().await;
        for (path, body) in [
            ("/api/public/slo-status", r#"[{"from":"slo"}]"#),
            ("/api/public/live-status", r#"[{"from":"live"}]"#),
        ] {
            assert_eq!(
                get_with(test_state_with_watchman(&watchman), path).await,
                (StatusCode::OK, body.to_string()),
                "{path}"
            );
        }
        assert_eq!(get("/api/me").await, (StatusCode::OK, "null".to_string()));
    }

    #[tokio::test]
    async fn an_unreachable_watchman_is_a_bad_gateway() {
        for path in ["/api/public/slo-status", "/api/public/live-status"] {
            assert_eq!(get(path).await.0, StatusCode::BAD_GATEWAY, "{path}");
        }
    }
}
