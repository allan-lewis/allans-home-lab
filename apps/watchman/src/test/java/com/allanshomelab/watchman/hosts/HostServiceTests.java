package com.allanshomelab.watchman.hosts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostServiceTests {

  private PrometheusClient prometheus;

  @BeforeEach
  void setUp() {
    prometheus = mock(PrometheusClient.class);
    when(prometheus.query(ScrapeTargetService.QUERY)).thenReturn(List.of());
    when(prometheus.query(HostService.PUBLIC_IP_QUERY)).thenReturn(List.of());
  }

  private static Sample check(String name, String group, String value, double time) {
    return new Sample(Map.of("name", name, "group", group), value, time);
  }

  @Test
  void namesBecomeHostnamesAndPersonas() {
    assertThat(HostService.hostname("Castor (Applications)")).isEqualTo("castor");
    assertThat(HostService.hostname("  POLLUX  ")).isEqualTo("pollux");
    assertThat(HostService.hostname("")).isEqualTo("unknown");
    assertThat(HostService.persona("Castor (Applications)")).isEqualTo("Applications");
    assertThat(HostService.persona("Castor (unclosed")).isEmpty();
    assertThat(HostService.persona("Castor")).isEmpty();
  }

  @Test
  void joinsEachHostWithItsAddresses() {
    when(prometheus.query(HostService.GATUS_QUERY))
        .thenReturn(List.of(check("Pollux (Applications)", "Hosts (Local)", "1", 1766880000.5)));
    when(prometheus.query(ScrapeTargetService.QUERY))
        .thenReturn(
            List.of(
                new Sample(
                    Map.of("instance", "pollux", "job", "node", "target", "192.0.2.12:9100"), "1"),
                new Sample(
                    Map.of(
                        "instance",
                        "pollux",
                        "job",
                        "homelab-metrics",
                        "target",
                        "192.0.2.99:9102"),
                    "1")));
    when(prometheus.query(HostService.PUBLIC_IP_QUERY))
        .thenReturn(
            List.of(
                new Sample(
                    Map.of("instance", "pollux", "public_ip", "198.51.100.7"), "3325256711")));

    assertThat(new HostService(prometheus).fetch())
        .containsExactly(
            // The first scrape target by job order is homelab-metrics, so its host part wins.
            new HostStatus(
                "pollux",
                "Applications",
                "192.0.2.99",
                "198.51.100.7",
                HostStatus.State.UP,
                1766880000.5));
  }

  @Test
  void aFailedCheckIsDownAndMissingAddressesAreEmpty() {
    when(prometheus.query(HostService.GATUS_QUERY))
        .thenReturn(List.of(check("Regulus (Media)", "Hosts (Local)", "0", 1)));

    assertThat(new HostService(prometheus).fetch())
        .containsExactly(new HostStatus("regulus", "Media", "", "", HostStatus.State.DOWN, 1));
  }

  @Test
  void aHostCheckedTwiceKeepsTheLastResult() {
    when(prometheus.query(HostService.GATUS_QUERY))
        .thenReturn(
            List.of(
                check("Castor (Applications)", "Hosts (Local)", "0", 1),
                check("Castor (Applications)", "Hosts (Tailscale)", "1", 2)));

    assertThat(new HostService(prometheus).fetch())
        .extracting(HostStatus::status, HostStatus::timestamp)
        .containsExactly(org.assertj.core.groups.Tuple.tuple(HostStatus.State.UP, 2.0));
  }

  @Test
  void emptyPublicIpsAreIgnoredAndHostsSortByName() {
    when(prometheus.query(HostService.GATUS_QUERY))
        .thenReturn(
            List.of(
                check("Pollux (Applications)", "Hosts (Local)", "1", 1),
                check("Antares (Media)", "Hosts (Local)", "1", 1)));
    when(prometheus.query(HostService.PUBLIC_IP_QUERY))
        .thenReturn(
            List.of(
                new Sample(Map.of("instance", "antares", "public_ip", ""), "0"),
                new Sample(Map.of("instance", "antares", "public_ip", "198.51.100.7"), "1")));

    var hosts = new HostService(prometheus).fetch();

    assertThat(hosts).extracting(HostStatus::hostname).containsExactly("antares", "pollux");
    assertThat(hosts.getFirst().publicIp()).isEqualTo("198.51.100.7");
  }
}
