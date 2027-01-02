package com.allanshomelab.watchman.slo;

import static com.allanshomelab.watchman.slo.SloStatusService.DAILY_QUERY;
import static com.allanshomelab.watchman.slo.SloStatusService.HEADLINE_QUERY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Point;
import com.allanshomelab.watchman.prometheus.PrometheusClient.RangeSeries;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import com.allanshomelab.watchman.prometheus.PrometheusException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SloStatusServiceTests {

  private static final String AUTHENTIK = "sites-(allan's-home-lab)_authentik";
  private static final String GRAFANA = "sites-(allan's-home-lab)_grafana";
  private static final String PRIVATE = "hosts_castor";

  // 2026-12-28 02:40 UTC: the grid runs 2026-12-01 to 2026-12-28.
  private static final Instant NOW = Instant.parse("2026-12-28T02:40:00Z");

  private PrometheusClient prometheus;
  private SloStatusService service;

  @BeforeEach
  void setUp() {
    prometheus = mock(PrometheusClient.class);
    service = new SloStatusService(prometheus, Clock.fixed(NOW, ZoneOffset.UTC));
    when(prometheus.queryRange(eq(DAILY_QUERY), any(), any(), any())).thenReturn(List.of());
  }

  private void publicChecks(Map<String, String> labels) {
    publicChecks(List.of(labels));
  }

  private void publicChecks(Map<String, String> first, Map<String, String> second) {
    publicChecks(List.of(first, second));
  }

  private void publicChecks(List<Map<String, String>> labels) {
    when(prometheus.query(PublicChecks.QUERY))
        .thenReturn(labels.stream().map(l -> new Sample(l, "1")).toList());
  }

  private static Sample headline(String key, String name, String group, String value) {
    return new Sample(Map.of("key", key, "name", name, "group", group), value);
  }

  @Test
  void noPublicChecksMeansNoFurtherQueries() {
    when(prometheus.query(PublicChecks.QUERY)).thenReturn(List.of());

    assertThat(service.fetch()).isEmpty();
    verify(prometheus, never()).query(HEADLINE_QUERY);
  }

  @Test
  void onlyPublicChecksAreReportedWithTheirSloLabels() {
    publicChecks(
        Map.of(
            "key", AUTHENTIK,
            "slo_name", "Authentik",
            "slo_desc", "Identity provider",
            "slo_url", "https://authn.example.test"));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(
            List.of(
                headline(AUTHENTIK, "authentik", "Sites", "0.9993"),
                headline(PRIVATE, "castor", "Hosts", "1")));

    assertThat(service.fetch())
        .containsExactly(
            new SloCheckStatus(
                AUTHENTIK,
                "Authentik",
                "Sites",
                0.9993,
                List.of(),
                "Identity provider",
                "https://authn.example.test"));
  }

  @Test
  void emptySloLabelsCountAsUnsetAndTheNameFallsBackToGatus() {
    publicChecks(Map.of("key", GRAFANA, "slo_name", "", "slo_desc", ""));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(List.of(headline(GRAFANA, "Grafana", "Sites", "1")));

    var status = service.fetch().getFirst();

    assertThat(status.name()).isEqualTo("Grafana");
    assertThat(status.sloDesc()).isNull();
    assertThat(status.sloUrl()).isNull();
  }

  @Test
  void aNanHeadlineIsNull() {
    publicChecks(Map.of("key", GRAFANA));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(List.of(headline(GRAFANA, "Grafana", "Sites", "NaN")));

    assertThat(service.fetch().getFirst().pct28d()).isNull();
  }

  @Test
  void dailyGridHas28UtcDaysEndingTodayWithGapsAsNull() {
    publicChecks(Map.of("key", GRAFANA));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(List.of(headline(GRAFANA, "Grafana", "Sites", "1")));
    when(prometheus.queryRange(
            DAILY_QUERY, NOW.minus(Duration.ofDays(28)), NOW, Duration.ofDays(1)))
        .thenReturn(
            List.of(
                new RangeSeries(
                    Map.of("key", GRAFANA),
                    List.of(
                        // Before the window: dropped.
                        new Point(Instant.parse("2026-11-30T02:40:00Z"), "0.5"),
                        new Point(Instant.parse("2026-12-01T02:40:00Z"), "1"),
                        new Point(Instant.parse("2026-12-02T02:40:00Z"), "NaN"),
                        new Point(Instant.parse("2026-12-28T02:40:00Z"), "0.98")))));

    var daily = service.fetch().getFirst().daily();

    assertThat(daily).hasSize(28);
    assertThat(daily.getFirst()).isEqualTo(new DailySloStatus("2026-12-01", 1.0));
    assertThat(daily.get(1)).isEqualTo(new DailySloStatus("2026-12-02", null));
    assertThat(daily.get(2)).isEqualTo(new DailySloStatus("2026-12-03", null));
    assertThat(daily.getLast()).isEqualTo(new DailySloStatus("2026-12-28", 0.98));
  }

  @Test
  void sortsByName() {
    publicChecks(Map.of("key", AUTHENTIK), Map.of("key", GRAFANA));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(
            List.of(
                headline(GRAFANA, "Grafana", "Sites", "1"),
                headline(AUTHENTIK, "Authentik", "Sites", "1")));

    assertThat(service.fetch())
        .extracting(SloCheckStatus::name)
        .containsExactly("Authentik", "Grafana");
  }

  @Test
  void aFailedRefreshKeepsThePreviousStatuses() {
    publicChecks(Map.of("key", GRAFANA));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(List.of(headline(GRAFANA, "Grafana", "Sites", "1")));
    service.refresh();

    when(prometheus.query(HEADLINE_QUERY)).thenThrow(new PrometheusException("down", null));
    service.refresh();

    assertThat(service.current()).extracting(SloCheckStatus::key).containsExactly(GRAFANA);
  }

  @Test
  void readsTheHeadlineRuleOverTwoRunsSoItsTimingDoesntMatter() {
    assertThat(HEADLINE_QUERY).isEqualTo("last_over_time(homelab_slo_28d[10m])");
  }

  @Test
  void aRefreshInTheRecordingRuleGapKeepsThePreviousStatuses() {
    publicChecks(Map.of("key", AUTHENTIK, "slo_name", "Authentik"));
    when(prometheus.query(HEADLINE_QUERY))
        .thenReturn(List.of(headline(AUTHENTIK, "authentik", "Sites", "0.9993")));
    service.refresh();

    // The gap: the public checks are all there, but the headline query finds nothing.
    when(prometheus.query(HEADLINE_QUERY)).thenReturn(List.of());
    service.refresh();

    assertThat(service.current()).extracting(SloCheckStatus::key).containsExactly(AUTHENTIK);
  }
}
