package com.allanshomelab.watchman.auth;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * watchman is a stateless API: every call outside {@code /api/public/**} needs an Authentik access
 * token (a JWT) as {@code Authorization: Bearer}, and membership in the required group. There are
 * no sessions, cookies or login routes; operator handles the login and forwards the token.
 */
@Configuration
class SecurityConfig {

  /** Authorities granted from the token's {@code groups} claim carry this prefix. */
  static final String GROUP_PREFIX = "GROUP_";

  @Bean
  SecurityFilterChain api(HttpSecurity http, AuthProperties auth) throws Exception {
    http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/api/public/**")
                .permitAll()
                .anyRequest()
                .hasAuthority(GROUP_PREFIX + auth.requiredGroup()))
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                // Spring always serves RFC 9728 metadata at
                // /.well-known/oauth-protected-resource. Make it accurate: Authentik issues
                // the tokens, and they aren't bound to client certificates.
                .protectedResourceMetadata(metadata ->
                    metadata.protectedResourceMetadataCustomizer(builder ->
                        builder
                            .authorizationServer(auth.issuerUri().toString())
                            .tlsClientCertificateBoundAccessTokens(false))))
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // Bearer tokens only, never cookies, so there's nothing for CSRF to forge.
        .csrf(csrf -> csrf.disable())
        .httpBasic(basic -> basic.disable())
        .formLogin(form -> form.disable())
        .logout(logout -> logout.disable())
        .headers(Customizer.withDefaults());
    return http.build();
  }

  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(groupAuthorities());
    return converter;
  }

  /** Maps each name in the token's {@code groups} claim to a {@code GROUP_<name>} authority. */
  static JwtGrantedAuthoritiesConverter groupAuthorities() {
    var groups = new JwtGrantedAuthoritiesConverter();
    groups.setAuthoritiesClaimName("groups");
    groups.setAuthorityPrefix(GROUP_PREFIX);
    return groups;
  }

  /**
   * Fetches Authentik's discovery document and signing keys on first use rather than at startup, so
   * watchman starts (and serves its public endpoints) even while Authentik is down.
   */
  @Bean
  JwtDecoder jwtDecoder(AuthProperties auth) {
    return new SupplierJwtDecoder(() -> {
      var decoder = NimbusJwtDecoder.withIssuerLocation(auth.issuerUri().toString()).build();
      decoder.setJwtValidator(tokenValidator(auth));
      return decoder;
    });
  }

  /** Issuer (exact match), expiry and not-before (with Spring's default skew), and audience. */
  static OAuth2TokenValidator<Jwt> tokenValidator(AuthProperties auth) {
    List<String> audiences = auth.audiences();
    OAuth2TokenValidator<Jwt> audience =
        new JwtClaimValidator<List<String>>(
            JwtClaimNames.AUD, aud -> aud != null && aud.stream().anyMatch(audiences::contains));
    return new DelegatingOAuth2TokenValidator<>(
        JwtValidators.createDefaultWithIssuer(auth.issuerUri().toString()), audience);
  }
}
