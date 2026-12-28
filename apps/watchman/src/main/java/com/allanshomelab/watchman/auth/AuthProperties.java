package com.allanshomelab.watchman.auth;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Which Authentik tokens watchman accepts, and who may use them. Checked at startup, so a missing
 * or unresolved setting stops watchman instead of quietly rejecting every token.
 *
 * @param issuerUri the Authentik issuer of operator's app; its JWKS signs every accepted token
 * @param audiences accepted {@code aud} values: operator's Authentik client ID
 * @param requiredGroup the group, from the token's {@code groups} claim, that every non-public call
 *     needs
 */
@ConfigurationProperties("watchman.auth")
public record AuthProperties(URI issuerUri, List<String> audiences, String requiredGroup) {

  public AuthProperties {
    if (issuerUri == null || issuerUri.toString().isBlank()) {
      throw new IllegalArgumentException("WATCHMAN_AUTH_ISSUER_URI must be set");
    }
    if (audiences == null
        || audiences.isEmpty()
        || audiences.stream().anyMatch(a -> a == null || a.isBlank() || a.contains("${"))) {
      throw new IllegalArgumentException(
          "WATCHMAN_AUTH_AUDIENCES must be set to operator's Authentik client ID(s)");
    }
    if (requiredGroup == null || requiredGroup.isBlank()) {
      throw new IllegalArgumentException("WATCHMAN_AUTH_REQUIRED_GROUP must not be blank");
    }
    audiences = List.copyOf(audiences);
  }
}
