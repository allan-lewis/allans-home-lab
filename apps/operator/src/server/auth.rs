use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::Redirect,
};
use tracing::{error, info, warn};

use openidconnect::{
    AuthorizationCode, ClientId, ClientSecret, CsrfToken, IssuerUrl, Nonce, RedirectUrl, Scope,
    TokenResponse,
    core::{CoreAuthenticationFlow, CoreClient, CoreProviderMetadata},
};

use tower_sessions::Session;

use super::{
    AppState,
    models::{AuthCallbackParams, User},
};

fn internal_error(message: impl std::fmt::Display) -> (StatusCode, String) {
    error!(error = %message, "auth error");

    (
        StatusCode::INTERNAL_SERVER_ERROR,
        "Authentication failed".to_string(),
    )
}

pub async fn login(
    State(state): State<AppState>,
    session: Session,
) -> Result<Redirect, (StatusCode, String)> {
    info!("starting OIDC login");

    let http_client = reqwest::Client::builder()
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(internal_error)?;

    let provider_metadata = CoreProviderMetadata::discover_async(
        IssuerUrl::new(state.config.auth.issuer_url.clone()).map_err(internal_error)?,
        &http_client,
    )
    .await
    .map_err(internal_error)?;

    let oidc_client = CoreClient::from_provider_metadata(
        provider_metadata,
        ClientId::new(state.config.auth.client_id.clone()),
        Some(ClientSecret::new(state.config.auth.client_secret.clone())),
    )
    .set_redirect_uri(
        RedirectUrl::new(state.config.auth.redirect_uri.clone()).map_err(internal_error)?,
    );

    let (auth_url, csrf_token, nonce) = oidc_client
        .authorize_url(
            CoreAuthenticationFlow::AuthorizationCode,
            CsrfToken::new_random,
            Nonce::new_random,
        )
        .add_scope(Scope::new("openid".to_string()))
        .add_scope(Scope::new("profile".to_string()))
        .add_scope(Scope::new("email".to_string()))
        .url();

    session
        .insert("oauth_csrf", csrf_token.secret())
        .await
        .map_err(internal_error)?;

    session
        .insert("oauth_nonce", nonce.secret())
        .await
        .map_err(internal_error)?;

    Ok(Redirect::to(auth_url.as_str()))
}

pub async fn auth_callback(
    State(state): State<AppState>,
    session: Session,
    Query(params): Query<AuthCallbackParams>,
) -> Result<Redirect, (StatusCode, String)> {
    let expected_state: Option<String> = session.get("oauth_csrf").await.map_err(internal_error)?;

    let Some(expected_state) = expected_state else {
        warn!("missing OAuth state");

        return Err((StatusCode::BAD_REQUEST, "Missing OAuth state".to_string()));
    };

    if params.state != expected_state {
        warn!("invalid OAuth state");

        return Err((StatusCode::BAD_REQUEST, "Invalid OAuth state".to_string()));
    }

    let nonce_value: Option<String> = session.get("oauth_nonce").await.map_err(internal_error)?;

    let Some(nonce_value) = nonce_value else {
        warn!("missing OAuth nonce");

        return Err((StatusCode::BAD_REQUEST, "Missing OAuth nonce".to_string()));
    };

    let http_client = reqwest::Client::builder()
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(internal_error)?;

    let provider_metadata = CoreProviderMetadata::discover_async(
        IssuerUrl::new(state.config.auth.issuer_url.clone()).map_err(internal_error)?,
        &http_client,
    )
    .await
    .map_err(internal_error)?;

    let oidc_client = CoreClient::from_provider_metadata(
        provider_metadata,
        ClientId::new(state.config.auth.client_id.clone()),
        Some(ClientSecret::new(state.config.auth.client_secret.clone())),
    )
    .set_redirect_uri(
        RedirectUrl::new(state.config.auth.redirect_uri.clone()).map_err(internal_error)?,
    );

    let token_response = oidc_client
        .exchange_code(AuthorizationCode::new(params.code))
        .map_err(internal_error)?
        .request_async(&http_client)
        .await
        .map_err(internal_error)?;

    let id_token = token_response
        .id_token()
        .ok_or_else(|| internal_error("provider did not return an ID token"))?;

    let id_token_verifier = oidc_client.id_token_verifier();
    let nonce = Nonce::new(nonce_value);

    let claims = id_token
        .claims(&id_token_verifier, &nonce)
        .map_err(internal_error)?;

    let name = claims
        .name()
        .and_then(|name| name.get(None))
        .map(|name| name.to_string())
        .unwrap_or_else(|| claims.subject().as_str().to_string());

    let email = claims
        .email()
        .map(|email| email.as_str().to_string())
        .unwrap_or_else(|| "".to_string());

    let user = User { name, email };

    info!(email = %user.email, name = %user.name, "user authenticated");

    // A new session ID on login, so an ID set before authenticating
    // (session fixation) never becomes an authenticated session.
    session.cycle_id().await.map_err(internal_error)?;

    session.insert("user", user).await.map_err(internal_error)?;

    session
        .remove::<String>("oauth_csrf")
        .await
        .map_err(internal_error)?;

    session
        .remove::<String>("oauth_nonce")
        .await
        .map_err(internal_error)?;

    Ok(Redirect::to("/"))
}

pub async fn logout(session: Session) -> Result<Redirect, (StatusCode, String)> {
    session.delete().await.map_err(internal_error)?;
    Ok(Redirect::to("/"))
}
