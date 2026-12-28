package com.allanshomelab.watchman.slo;

import static com.allanshomelab.watchman.slo.LiveStatusService.CURRENT_QUERY;
import static com.allanshomelab.watchman.slo.LiveStatusService.HOURLY_QUERY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import com.allanshomelab.watchman.prometheus.PrometheusException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LiveStatusServiceTests {

  // Gatus keys contain parentheses and apostrophes.
  private static final String AUTHENTIK = "sites-(allan's-home-lab)_authentik";
  private static final String GRAFANA = "sites-(allan's-home-lab)_grafana";
  private static final String IMMICH = "sites-(allan---vaia)_immich";

  private PrometheusClient prometheus;
  private LiveStatusService service;

  @BeforeEach
  void setUp() {
    prometheus = mock(PrometheusClient.class);
    service = new LiveStatusService(prometheus);
  }

  private static Sample sample(String key, String value) {
    return new Sample(Map.of("key", key), value);
  }

  @Test
  void downWinsOverTheHourlyRatio() {
    when(prometheus.query(CURRENT_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "0")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));

    assertThat(service.fetch()).containsExactly(new LiveCheckStatus(AUTHENTIK, LiveState.DOWN));
  }

  @Test
  void upWithAFailureInTheLastHourIsUnstable() {
    when(prometheus.query(CURRENT_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "0.9833")));

    assertThat(service.fetch()).containsExactly(new LiveCheckStatus(AUTHENTIK, LiveState.UNSTABLE));
  }

  @Test
  void upWithACleanHourIsHealthy() {
    when(prometheus.query(CURRENT_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));

    assertThat(service.fetch()).containsExactly(new LiveCheckStatus(AUTHENTIK, LiveState.HEALTHY));
  }

  @Test
  void noHourlyDataCountsAsHealthy() {
    when(prometheus.query(CURRENT_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of(sample(GRAFANA, "0.5")));

    assertThat(service.fetch()).containsExactly(new LiveCheckStatus(AUTHENTIK, LiveState.HEALTHY));
  }

  // Plain string order, as operator sorted them: ' (0x27) comes before - (0x2d).
  @Test
  void sortsByKeyAndSkipsSeriesWithoutOne() {
    when(prometheus.query(CURRENT_QUERY))
        .thenReturn(
            List.of(
                sample(IMMICH, "1"),
                sample(GRAFANA, "1"),
                new Sample(Map.of("name", "no key"), "1"),
                sample(AUTHENTIK, "1")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of());

    assertThat(service.fetch())
        .extracting(LiveCheckStatus::key)
        .containsExactly(AUTHENTIK, GRAFANA, IMMICH);
  }

  @Test
  void aFailedRefreshKeepsThePreviousStatuses() {
    when(prometheus.query(CURRENT_QUERY)).thenReturn(List.of(sample(AUTHENTIK, "1")));
    when(prometheus.query(HOURLY_QUERY)).thenReturn(List.of());
    service.refresh();

    when(prometheus.query(CURRENT_QUERY)).thenThrow(new PrometheusException("down", null));
    service.refresh();

    assertThat(service.current())
        .containsExactly(new LiveCheckStatus(AUTHENTIK, LiveState.HEALTHY));
  }

  @Test
  void isEmptyBeforeTheFirstRefresh() {
    assertThat(service.current()).isEmpty();
  }
}
