package com.allanshomelab.watchman.auth;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class WhoAmIController {

  /**
   * Who the token says the caller is.
   *
   * @param subject the token's {@code sub}
   * @param username Authentik's {@code preferred_username}
   * @param name the display name
   * @param email the email address
   * @param groups the caller's Authentik groups
   */
  record WhoAmI(
      String subject,
      @Nullable String username,
      @Nullable String name,
      @Nullable String email,
      List<String> groups) {}

  /** The caller's identity, as watchman sees it. Needs a token with the required group. */
  @GetMapping("/api/whoami")
  WhoAmI whoAmI(@AuthenticationPrincipal Jwt jwt) {
    List<String> groups = jwt.getClaimAsStringList("groups");
    return new WhoAmI(
        jwt.getSubject(),
        jwt.getClaimAsString("preferred_username"),
        jwt.getClaimAsString("name"),
        jwt.getClaimAsString("email"),
        groups == null ? List.of() : groups);
  }
}
