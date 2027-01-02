use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::Redirect,
};
use serde::{Deserialize, Serialize};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tracing::{error, info, warn};

use openidconnect::{
    AuthorizationCode, ClientId, ClientSecret, CsrfToken, EndpointMaybeSet, EndpointNotSet,
    EndpointSet, IssuerUrl, Nonce, OAuth2TokenResponse, RedirectUrl, RefreshToken, Scope,
    TokenResponse,
    core::{CoreAuthenticationFlow, CoreClient, CoreProviderMetadata, CoreTokenResponse},
};

use oauth2_reqwest::ReqwestClient;
use tower_sessions::Session;

use super::{
    AppState,
    models::{AuthCallbackParams, User},
};

/// The session key for the user's Authentik tokens. They stay server-side:
/// the browser only ever holds the session cookie.
const TOKENS_KEY: &str = "tokens";

/// Refresh the access token when it has less than this left, so it can't
/// expire between the check and watchman verifying it.
const REFRESH_MARGIN: Duration = Duration::from_secs(30);

/// Used when Authentik doesn't say how long an access token lasts.
const DEFAULT_TOKEN_LIFETIME: Duration = Duration::from_secs(60);

/// A client for operator's Authentik application, as built from its
/// discovery document.
type OidcClient = CoreClient<
    EndpointSet,
    EndpointNotSet,
    EndpointNotSet,
    EndpointNotSet,
    EndpointMaybeSet,
    EndpointMaybeSet,
>;

/// The user's Authentik tokens, kept in the session for calls to watchman.
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Tokens {
    access_token: String,
    refresh_token: Option<String>,
    /// When the access token expires, in Unix seconds.
    expires_at: u64,
}

impl Tokens {
    fn from_response(response: &CoreTokenResponse, previous_refresh: Option<String>) -> Self {
        let lifetime = response.expires_in().unwrap_or(DEFAULT_TOKEN_LIFETIME);
        Self {
            access_token: response.access_token().secret().clone(),
            // Authentik may rotate the refresh token; keep the old one if not.
            refresh_token: response
                .refresh_token()
                .map(|token| token.secret().clone())
                .or(previous_refresh),
            expires_at: unix_now() + lifetime.as_secs(),
        }
    }

    fn needs_refresh(&self, now: u64) -> bool {
        now + REFRESH_MARGIN.as_secs() >= self.expires_at
    }
}

fn unix_now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_secs())
        .unwrap_or_default()
}

fn internal_error(message: impl std::fmt::Display) -> (StatusCode, String) {
    error!(error = %message, "auth error");

    (
        StatusCode::INTERNAL_SERVER_ERROR,
        "Authentication failed".to_string(),
    )
}

fn http_client() -> Result<ReqwestClient, reqwest::Error> {
    // No redirects, as the openidconnect crate requires against SSRF.
    reqwest::Client::builder()
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map(ReqwestClient::from)
}

async fn oidc_client(state: &AppState, http_client: &ReqwestClient) -> Result<OidcClient, String> {
    let provider_metadata = CoreProviderMetadata::discover_async(
        IssuerUrl::new(state.config.auth.issuer_url.clone()).map_err(|e| e.to_string())?,
        http_client,
    )
    .await
    .map_err(|e| e.to_string())?;

    Ok(CoreClient::from_provider_metadata(
        provider_metadata,
        ClientId::new(state.config.auth.client_id.clone()),
        Some(ClientSecret::new(state.config.auth.client_secret.clone())),
    )
    .set_redirect_uri(
        RedirectUrl::new(state.config.auth.redirect_uri.clone()).map_err(|e| e.to_string())?,
    ))
}

pub async fn login(
    State(state): State<AppState>,
    session: Session,
) -> Result<Redirect, (StatusCode, String)> {
    info!("starting OIDC login");

    let http_client = http_client().map_err(internal_error)?;
    let oidc_client = oidc_client(&state, &http_client)
        .await
        .map_err(internal_error)?;

    let (auth_url, csrf_token, nonce) = oidc_client
        .authorize_url(
            CoreAuthenticationFlow::AuthorizationCode,
            CsrfToken::new_random,
            Nonce::new_random,
        )
        .add_scope(Scope::new("openid".to_string()))
        .add_scope(Scope::new("profile".to_string()))
        .add_scope(Scope::new("email".to_string()))
        // A refresh token, so the access token watchman checks can stay short-lived.
        .add_scope(Scope::new("offline_access".to_string()))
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

    let http_client = http_client().map_err(internal_error)?;
    let oidc_client = oidc_client(&state, &http_client)
        .await
        .map_err(internal_error)?;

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
    let tokens = Tokens::from_response(&token_response, None);

    if tokens.refresh_token.is_none() {
        warn!("Authentik returned no refresh token; is offline_access allowed on the provider?");
    }

    info!(email = %user.email, name = %user.name, "user authenticated");

    // A new session ID on login, so an ID set before authenticating
    // (session fixation) never becomes an authenticated session.
    session.cycle_id().await.map_err(internal_error)?;

    session.insert("user", user).await.map_err(internal_error)?;
    session
        .insert(TOKENS_KEY, tokens)
        .await
        .map_err(internal_error)?;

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

/// The access token to send watchman for this session, refreshed first if
/// it's about to expire. If there's no token, or it can't be refreshed, the
/// session is ended and the caller gets `401`: the user has to log in again.
pub async fn access_token(state: &AppState, session: &Session) -> Result<String, StatusCode> {
    let tokens: Option<Tokens> = session.get(TOKENS_KEY).await.unwrap_or_else(|error| {
        warn!(%error, "failed to read tokens from session");
        None
    });

    let Some(tokens) = tokens else {
        return Err(StatusCode::UNAUTHORIZED);
    };

    if !tokens.needs_refresh(unix_now()) {
        return Ok(tokens.access_token);
    }

    match refresh(state, &tokens).await {
        Ok(refreshed) => {
            let access_token = refreshed.access_token.clone();
            if let Err(error) = session.insert(TOKENS_KEY, refreshed).await {
                warn!(%error, "failed to store refreshed tokens");
            }
            Ok(access_token)
        }
        Err(error) => {
            warn!(%error, "token refresh failed; ending the session");
            let _ = session.flush().await;
            Err(StatusCode::UNAUTHORIZED)
        }
    }
}

async fn refresh(state: &AppState, tokens: &Tokens) -> Result<Tokens, String> {
    let refresh_token = tokens
        .refresh_token
        .clone()
        .ok_or_else(|| "no refresh token in the session".to_string())?;

    let http_client = http_client().map_err(|e| e.to_string())?;
    let oidc_client = oidc_client(state, &http_client).await?;

    let response = oidc_client
        .exchange_refresh_token(&RefreshToken::new(refresh_token.clone()))
        .map_err(|e| e.to_string())?
        .request_async(&http_client)
        .await
        .map_err(|e| e.to_string())?;

    Ok(Tokens::from_response(&response, Some(refresh_token)))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tokens(expires_at: u64) -> Tokens {
        Tokens {
            access_token: "a".to_string(),
            refresh_token: Some("r".to_string()),
            expires_at,
        }
    }

    #[test]
    fn a_fresh_token_is_used_as_is() {
        assert!(!tokens(1_000).needs_refresh(900));
    }

    #[test]
    fn a_token_inside_the_margin_is_refreshed() {
        assert!(tokens(1_000).needs_refresh(971));
        assert!(tokens(1_000).needs_refresh(1_000));
        assert!(tokens(1_000).needs_refresh(2_000));
    }
}
