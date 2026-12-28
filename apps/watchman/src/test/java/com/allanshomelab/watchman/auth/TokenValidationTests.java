package com.allanshomelab.watchman.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Real RS256 tokens through a real decoder with watchman's validator: the checks Spring's test
 * helpers skip. Authentik's tokens look like these: {@code aud} is a single string (the client ID).
 */
class TokenValidationTests {

  private static final String ISSUER = "https://authn.example.test/application/o/operator/";
  private static final String CLIENT = "operator-client";

  private static KeyPair authentik;
  private static KeyPair stranger;
  private static JwtDecoder decoder;

  @BeforeAll
  static void setUp() throws NoSuchAlgorithmException {
    var generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    authentik = generator.generateKeyPair();
    stranger = generator.generateKeyPair();

    var nimbus = NimbusJwtDecoder.withPublicKey((RSAPublicKey) authentik.getPublic()).build();
    nimbus.setJwtValidator(
        SecurityConfig.tokenValidator(
            new AuthProperties(URI.create(ISSUER), List.of(CLIENT), "homelab-operators")));
    decoder = nimbus;
  }

  private static String token(KeyPair signer, Consumer<JWTClaimsSet.Builder> customize)
      throws JOSEException {
    var now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .audience(CLIENT)
            .subject("abc123")
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(300)))
            .claim("groups", List.of("homelab-operators"));
    customize.accept(claims);
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
    jwt.sign(new RSASSASigner(signer.getPrivate()));
    return jwt.serialize();
  }

  @Test
  void acceptsAValidAuthentikToken() throws JOSEException {
    var jwt = decoder.decode(token(authentik, claims -> {}));

    assertThat(jwt.getSubject()).isEqualTo("abc123");
    assertThat(jwt.getAudience()).containsExactly(CLIENT);
  }

  @Test
  void rejectsAnotherApplicationsToken() throws JOSEException {
    var token = token(authentik, claims -> claims.audience("grafana-client"));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsATokenWithNoAudience() throws JOSEException {
    var token = token(authentik, claims -> claims.audience((String) null));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsAnotherIssuer() throws JOSEException {
    var token =
        token(
            authentik,
            claims -> claims.issuer("https://authn.example.test/application/o/grafana/"));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsAnExpiredToken() throws JOSEException {
    var token =
        token(
            authentik,
            claims ->
                claims
                    .issueTime(Date.from(Instant.now().minusSeconds(900)))
                    .expirationTime(Date.from(Instant.now().minusSeconds(600))));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsATokenSignedWithAnotherKey() throws JOSEException {
    var token = token(stranger, claims -> {});

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }
}
