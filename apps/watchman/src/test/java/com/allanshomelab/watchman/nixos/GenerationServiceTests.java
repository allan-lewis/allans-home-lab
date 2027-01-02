package com.allanshomelab.watchman.nixos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GenerationServiceTests {

  private static Sample info(String instance, String bootedIsCurrent) {
    return new Sample(
        Map.of(
            "instance", instance,
            "booted_is_current", bootedIsCurrent,
            "booted_generation", "41",
            "current_generation", "42",
            "booted_version", "26.11.20261223.a70507a",
            "current_version", "26.11.20261223.a70507a",
            "booted_system", "/nix/store/aaa-nixos-system",
            "current_system", "/nix/store/bbb-nixos-system"),
        "1");
  }

  @Test
  void mapsEveryLabelAndSortsByHost() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(GenerationService.QUERY))
        .thenReturn(List.of(info("pollux", "true"), info("castor", "false")));

    var generations = new GenerationService(prometheus).fetch();

    assertThat(generations)
        .extracting(NixosGeneration::instance)
        .containsExactly("castor", "pollux");
    assertThat(generations.getFirst())
        .isEqualTo(
            new NixosGeneration(
                "castor",
                false,
                "41",
                "42",
                "26.11.20261223.a70507a",
                "26.11.20261223.a70507a",
                "/nix/store/aaa-nixos-system",
                "/nix/store/bbb-nixos-system"));
    assertThat(generations.get(1).bootedIsCurrent()).isTrue();
  }

  @Test
  void onlyTheExactStringTrueCountsAsCurrent() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(GenerationService.QUERY))
        .thenReturn(
            List.of(info("a", "1"), info("b", "TRUE"), new Sample(Map.of("instance", "c"), "1")));

    assertThat(new GenerationService(prometheus).fetch())
        .extracting(NixosGeneration::bootedIsCurrent)
        .containsExactly(false, false, false);
  }

  @Test
  void keepsOnlyTheNewestSeriesPerHost() {
    // After a castor reboot: the pre-reboot series (generation 185, no longer booted) lingers
    // next to the new one (192), because Prometheus went down too and never marked it stale.
    var stale =
        new Sample(
            Map.of("instance", "castor", "booted_generation", "185", "booted_is_current", "false"),
            "1798829675.0");
    var fresh =
        new Sample(
            Map.of("instance", "castor", "booted_generation", "192", "booted_is_current", "true"),
            "1798829990.0");
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(GenerationService.QUERY))
        .thenReturn(List.of(fresh, info("pollux", "true"), stale));

    var generations = new GenerationService(prometheus).fetch();

    assertThat(generations)
        .extracting(NixosGeneration::instance, NixosGeneration::bootedGeneration)
        .containsExactly(tuple("castor", "192"), tuple("pollux", "41"));
  }
}
