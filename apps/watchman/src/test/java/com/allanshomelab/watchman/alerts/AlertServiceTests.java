package com.allanshomelab.watchman.alerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.alertmanager.AlertmanagerClient;
import com.allanshomelab.watchman.alertmanager.AlertmanagerClient.Alert;
import com.allanshomelab.watchman.alertmanager.AlertmanagerClient.Silence;
import com.allanshomelab.watchman.alertmanager.AlertmanagerException;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AlertServiceTests {

  private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
  private static final Map<String, String> HOST_DOWN =
      Map.of(
          "alertname", "HostDown",
          "instance", "pollux",
          "rulegroup", "homelabRules",
          "severity", "critical");

  private PrometheusClient prometheus;
  private AlertmanagerClient alertmanager;
  private AlertService service;

  @BeforeEach
  void setUp() {
    prometheus = mock(PrometheusClient.class);
    alertmanager = mock(AlertmanagerClient.class);
    service = new AlertService(prometheus, alertmanager, Clock.fixed(NOW, ZoneOffset.UTC));
    when(alertmanager.alerts()).thenReturn(List.of());
    when(alertmanager.silences()).thenReturn(List.of());
  }

  @Test
  void keysJoinTheIdentifyingLabels() {
    assertThat(AlertService.key(HOST_DOWN)).isEqualTo("HostDown::homelabRules:pollux");
    assertThat(AlertService.key(Map.of())).isEqualTo("unknown:::");
  }

  @Test
  void anUnsilencedAlert() {
    when(prometheus.query(AlertService.QUERY))
        .thenReturn(List.of(new Sample(HOST_DOWN, "1", 1766923200.5)));

    assertThat(service.fetch())
        .containsExactly(
            new FiringAlert(
                "HostDown::homelabRules:pollux",
                "HostDown",
                "",
                "homelabRules",
                "critical",
                "pollux",
                1766923200.5,
                false,
                0,
                null));
  }

  @Test
  void countsOnlyActiveUnexpiredSilencesAndReportsTheLongest() {
    when(prometheus.query(AlertService.QUERY)).thenReturn(List.of(new Sample(HOST_DOWN, "1")));
    when(alertmanager.alerts())
        .thenReturn(
            List.of(new Alert(HOST_DOWN, List.of("short", "long", "pending", "past", "gone"))));
    when(alertmanager.silences())
        .thenReturn(
            List.of(
                new Silence("short", NOW.plusSeconds(60), "active"),
                new Silence("long", NOW.plusMillis(7_200_500), "active"),
                new Silence("pending", NOW.plusSeconds(9_999), "pending"),
                new Silence("past", NOW.minusSeconds(1), "active")));

    var alert = service.fetch().getFirst();

    assertThat(alert.silenced()).isTrue();
    assertThat(alert.silenceCount()).isEqualTo(2);
    assertThat(alert.longestSilenceRemainingSeconds()).isEqualTo(7200.5);
  }

  @Test
  void anUnreadableActiveSilenceFailsTheRefresh() {
    when(prometheus.query(AlertService.QUERY)).thenReturn(List.of(new Sample(HOST_DOWN, "1")));
    when(alertmanager.silences()).thenReturn(List.of(new Silence("s1", null, "active")));

    assertThatThrownBy(service::fetch).isInstanceOf(AlertmanagerException.class);
  }

  @Test
  void anUnreadableExpiredSilenceIsIgnored() {
    when(prometheus.query(AlertService.QUERY)).thenReturn(List.of(new Sample(HOST_DOWN, "1")));
    when(alertmanager.silences()).thenReturn(List.of(new Silence("s1", null, "expired")));

    assertThat(service.fetch()).hasSize(1);
  }

  @Test
  void sortsBySeverityRuleGroupNameAndInstance() {
    when(prometheus.query(AlertService.QUERY))
        .thenReturn(
            List.of(
                new Sample(Map.of("alertname", "B", "severity", "warning", "rulegroup", "g"), "1"),
                new Sample(Map.of("alertname", "A", "severity", "warning", "rulegroup", "g"), "1"),
                new Sample(
                    Map.of("alertname", "Z", "severity", "critical", "rulegroup", "g"), "1")));

    assertThat(service.fetch()).extracting(FiringAlert::alertname).containsExactly("Z", "A", "B");
  }

  @Test
  void aFailedRefreshKeepsThePreviousAlerts() {
    when(prometheus.query(AlertService.QUERY)).thenReturn(List.of(new Sample(HOST_DOWN, "1")));
    service.refresh();

    when(alertmanager.alerts()).thenThrow(new AlertmanagerException("down", null));
    service.refresh();

    assertThat(service.current()).hasSize(1);
  }
}
