package com.allanshomelab.watchman;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

class StartupTests {

  @Test
  void refusesToStartWithoutPrometheusUrl() {
    var app =
        new SpringApplicationBuilder(WatchmanApplication.class)
            .properties("server.port=0", "watchman.polling.enabled=false");

    assertThatThrownBy(app::run).hasStackTraceContaining("PROMETHEUS_URL");
  }
}
