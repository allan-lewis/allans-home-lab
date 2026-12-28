package com.allanshomelab.watchman;

import static org.assertj.core.api.Assertions.assertThat;

import com.allanshomelab.watchman.prometheus.PrometheusProperties;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "watchman.polling.enabled=false")
class StartupTests {

  @Autowired private PrometheusProperties prometheus;

  @Test
  void defaultsToTheHomelabPrometheus() {
    assertThat(prometheus.url())
        .isEqualTo(URI.create("https://prometheus.nixos.allanshomelab.com"));
  }
}
