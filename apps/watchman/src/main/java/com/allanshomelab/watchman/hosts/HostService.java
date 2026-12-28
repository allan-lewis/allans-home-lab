package com.allanshomelab.watchman.hosts;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Every host Gatus pings, joined with its LAN address (from Prometheus's scrape targets) and its
 * public IP (from herald).
 */
@Service
public final class HostService {

  static final String GATUS_QUERY =
      "gatus_results_endpoint_success{group=\"Hosts (Local)\"}"
          + " or gatus_results_endpoint_success{group=\"Hosts (Tailscale)\"}";
  static final String PUBLIC_IP_QUERY = "homelab_public_ip_numeric";

  private final PrometheusClient prometheus;
  private final CachedView<HostStatus> view = new CachedView<>("hosts", this::fetch);

  public HostService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  public List<HostStatus> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.hosts.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<HostStatus> fetch() {
    // One result per host. A host checked both locally and over Tailscale keeps whichever
    // Prometheus returns last, as operator did.
    var checks = new LinkedHashMap<String, Sample>();
    for (var sample : prometheus.query(GATUS_QUERY)) {
      checks.put(hostname(sample.labels().getOrDefault("name", "unknown")), sample);
    }

    var targets = ScrapeTargetService.read(prometheus);
    var publicIps =
        prometheus.query(PUBLIC_IP_QUERY).stream()
            .filter(sample -> !sample.label("public_ip").isEmpty())
            .sorted(Comparator.comparing(sample -> sample.label("instance")))
            .toList();

    return checks.entrySet().stream()
        .map(entry -> {
          var host = entry.getKey();
          var check = entry.getValue();
          return new HostStatus(
              host,
              persona(check.label("name")),
              ipAddress(host, targets),
              publicIp(host, publicIps),
              "1".equals(check.value()) ? HostStatus.State.UP : HostStatus.State.DOWN,
              check.timestamp());
        })
        .sorted(Comparator.comparing(HostStatus::hostname))
        .toList();
  }

  /** {@code Castor (Applications)} is {@code castor}. */
  static String hostname(String checkName) {
    var words = checkName.strip().split("\\s+");
    var first = words.length == 0 || words[0].isEmpty() ? "unknown" : words[0];
    return first.toLowerCase(Locale.ROOT);
  }

  /** {@code Castor (Applications)} is {@code Applications}; no parentheses is {@code ""}. */
  static String persona(String checkName) {
    var start = checkName.indexOf('(');
    if (start < 0) {
      return "";
    }
    var end = checkName.indexOf(')', start + 1);
    return end < 0 ? "" : checkName.substring(start + 1, end);
  }

  /** The host part of the host's first scrape target, e.g. {@code 192.168.10.105}. */
  static String ipAddress(String host, List<ScrapeTarget> targets) {
    return targets.stream()
        .filter(target -> target.instance().equals(host))
        .findFirst()
        .map(target -> {
          var colon = target.target().indexOf(':');
          return colon < 0 ? "" : target.target().substring(0, colon);
        })
        .orElse("");
  }

  /** The public IP herald reports for the host, if any. */
  static String publicIp(String host, List<Sample> publicIps) {
    return publicIps.stream()
        .filter(sample -> sample.label("instance").equals(host))
        .findFirst()
        .map(sample -> sample.label("public_ip"))
        .orElse("");
  }
}
