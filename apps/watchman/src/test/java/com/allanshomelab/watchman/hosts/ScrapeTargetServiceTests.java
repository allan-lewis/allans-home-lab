package com.allanshomelab.watchman.hosts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScrapeTargetServiceTests {

  @Test
  void mapsAndSortsByInstanceJobAndTarget() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(ScrapeTargetService.QUERY))
        .thenReturn(
            List.of(
                new Sample(Map.of("instance", "pollux", "job", "node", "target", "b:9100"), "1", 5),
                new Sample(Map.of("instance", "castor", "job", "node", "target", "a:9100"), "0", 5),
                new Sample(
                    Map.of("instance", "castor", "job", "gatus", "target", "a:8080"), "1", 5),
                new Sample(Map.of(), "1", 5)));

    assertThat(new ScrapeTargetService(prometheus).fetch())
        .containsExactly(
            new ScrapeTarget("castor", "gatus", "a:8080", 5, true),
            new ScrapeTarget("castor", "node", "a:9100", 5, false),
            new ScrapeTarget("pollux", "node", "b:9100", 5, true),
            new ScrapeTarget("unknown", "unknown", "", 5, true));
  }
}
