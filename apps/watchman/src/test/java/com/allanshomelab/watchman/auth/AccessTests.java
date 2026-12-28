package com.allanshomelab.watchman.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Who may call what, with tokens that are already decoded: signature, issuer, audience and expiry
 * are covered by {@link TokenValidationTests}. Authorities come from watchman's own converter, so
 * this also checks the groups claim mapping.
 */
@SpringBootTest(
    properties = {
      "PROMETHEUS_URL=http://prometheus.invalid",
      "WATCHMAN_AUTH_ISSUER_URI=https://issuer.invalid/",
      "WATCHMAN_AUTH_AUDIENCES=operator-client",
      "watchman.polling.enabled=false"
    })
@AutoConfigureMockMvc
class AccessTests {

  @Autowired private MockMvc mvc;
  private final org.springframework.core.convert.converter.Converter<
          org.springframework.security.oauth2.jwt.Jwt,
          java.util.Collection<org.springframework.security.core.GrantedAuthority>>
      converter = SecurityConfig.groupAuthorities();

  private JwtRequestPostProcessor tokenWithGroups(String... groups) {
    return jwt()
        .jwt(token ->
            token
                .subject("abc123")
                .claim("preferred_username", "allan")
                .claim("name", "Allan")
                .claim("email", "allan@example.test")
                .claim("groups", List.of(groups)))
        .authorities(converter);
  }

  @Test
  void noTokenIs401WithABearerChallenge() throws Exception {
    mvc.perform(get("/api/whoami"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.startsWith("Bearer")));
  }

  @Test
  void aTokenWithoutTheGroupIs403() throws Exception {
    mvc.perform(get("/api/whoami").with(tokenWithGroups("family")))
        .andExpect(status().isForbidden());
  }

  @Test
  void aTokenWithNoGroupsClaimIs403() throws Exception {
    mvc.perform(get("/api/whoami").with(jwt().authorities(converter)))
        .andExpect(status().isForbidden());
  }

  @Test
  void aMemberGetsTheirIdentity() throws Exception {
    mvc.perform(get("/api/whoami").with(tokenWithGroups("family", "homelab-operators")))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {"subject":"abc123","username":"allan","name":"Allan",
                     "email":"allan@example.test","groups":["family","homelab-operators"]}
                    """));
  }

  @Test
  void aMemberGets404ForUnknownPaths() throws Exception {
    mvc.perform(get("/api/nope").with(tokenWithGroups("homelab-operators")))
        .andExpect(status().isNotFound());
  }

  @Test
  void privateDataNeedsATokenWithTheGroup() throws Exception {
    for (var path :
        List.of(
            "/api/certificates",
            "/api/tasks",
            "/api/generations",
            "/api/hosts",
            "/api/up",
            "/api/alerts")) {
      mvc.perform(get(path)).andExpect(status().isUnauthorized());
      mvc.perform(get(path).with(tokenWithGroups("family"))).andExpect(status().isForbidden());
      mvc.perform(get(path).with(tokenWithGroups("homelab-operators")))
          .andExpect(status().isOk())
          .andExpect(content().json("[]"));
    }
  }

  @Test
  void publicEndpointsNeedNoToken() throws Exception {
    mvc.perform(get("/api/public/health")).andExpect(status().isOk());
    mvc.perform(get("/api/public/live-status")).andExpect(status().isOk());
    mvc.perform(get("/api/public/slo-status")).andExpect(status().isOk());
  }

  @Test
  void protectedResourceMetadataNamesAuthentik() throws Exception {
    mvc.perform(get("/.well-known/oauth-protected-resource"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {"authorization_servers":["https://issuer.invalid/"],
                     "bearer_methods_supported":["header"],
                     "tls_client_certificate_bound_access_tokens":false}
                    """));
  }

  @Test
  void noSessionCookieIsEverSet() throws Exception {
    mvc.perform(get("/api/whoami").with(tokenWithGroups("homelab-operators")))
        .andExpect(header().doesNotExist("Set-Cookie"));
  }
}
