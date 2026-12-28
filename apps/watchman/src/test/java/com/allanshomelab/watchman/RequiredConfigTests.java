package com.allanshomelab.watchman;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

class RequiredConfigTests {

  private static SpringApplicationBuilder app(String... properties) {
    return new SpringApplicationBuilder(WatchmanApplication.class)
        .properties("server.port=0", "watchman.polling.enabled=false")
        .properties(properties);
  }

  @Test
  void refusesToStartWithoutAnIssuer() {
    assertThatThrownBy(app("WATCHMAN_AUTH_AUDIENCES=operator-client")::run)
        .hasStackTraceContaining("WATCHMAN_AUTH_ISSUER_URI");
  }

  @Test
  void refusesToStartWithoutAudiences() {
    assertThatThrownBy(app("WATCHMAN_AUTH_ISSUER_URI=https://issuer.invalid/")::run)
        .hasStackTraceContaining("WATCHMAN_AUTH_AUDIENCES");
  }

  @Test
  void refusesToStartWithABlankGroup() {
    assertThatThrownBy(
            app(
                    "WATCHMAN_AUTH_ISSUER_URI=https://issuer.invalid/",
                    "WATCHMAN_AUTH_AUDIENCES=operator-client",
                    "WATCHMAN_AUTH_REQUIRED_GROUP= ")
                ::run)
        .hasStackTraceContaining("WATCHMAN_AUTH_REQUIRED_GROUP");
  }
}
