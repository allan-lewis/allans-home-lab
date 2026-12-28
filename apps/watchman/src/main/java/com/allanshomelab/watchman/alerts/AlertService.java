package com.allanshomelab.watchman.alerts;

import com.allanshomelab.watchman.alertmanager.AlertmanagerClient;
import com.allanshomelab.watchman.alertmanager.AlertmanagerClient.Silence;
import com.allanshomelab.watchman.alertmanager.AlertmanagerException;
import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Every firing Prometheus alert, with its silences from Alertmanager. Prometheus says what's
 * firing; Alertmanager says what's silenced, matched by {@code alertname:name:rulegroup:instance}.
 */
@Service
public final class AlertService {

  static final String QUERY = "ALERTS{alertstate=\"firing\"}";

  /** By severity, then rule group, alert name, name and instance. */
  static final Comparator<FiringAlert> ORDER =
      Comparator.comparing(FiringAlert::severity)
          .thenComparing(FiringAlert::rulegroup)
          .thenComparing(FiringAlert::alertname)
          .thenComparing(FiringAlert::name)
          .thenComparing(FiringAlert::instance);

  private final PrometheusClient prometheus;
  private final AlertmanagerClient alertmanager;
  private final Clock clock;
  private final CachedView<FiringAlert> view = new CachedView<>("alerts", this::fetch);

  @Autowired
  public AlertService(PrometheusClient prometheus, AlertmanagerClient alertmanager) {
    this(prometheus, alertmanager, Clock.systemUTC());
  }

  AlertService(PrometheusClient prometheus, AlertmanagerClient alertmanager, Clock clock) {
    this.prometheus = prometheus;
    this.alertmanager = alertmanager;
    this.clock = clock;
  }

  public List<FiringAlert> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.alerts.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<FiringAlert> fetch() {
    var firing = prometheus.query(QUERY);
    var now = clock.instant();

    // A silence counts only while it's active; Alertmanager also lists pending and expired ones.
    var activeSilenceEnds = new HashMap<String, Instant>();
    for (Silence silence : alertmanager.silences()) {
      if (!"active".equals(silence.state())) {
        continue;
      }
      if (silence.endsAt() == null) {
        // Unknowable silences would make the view wrong, so fail the refresh (and keep the
        // previous data) rather than guess.
        throw new AlertmanagerException("unreadable end time for silence " + silence.id(), null);
      }
      activeSilenceEnds.put(silence.id(), silence.endsAt());
    }

    var silencedByKey = new HashMap<String, List<String>>();
    for (var alert : alertmanager.alerts()) {
      silencedByKey.put(key(alert.labels()), alert.silencedBy());
    }

    return firing.stream()
        .map(sample -> {
          var key = key(sample.labels());
          var remaining =
              silencedByKey.getOrDefault(key, List.of()).stream()
                  .map(activeSilenceEnds::get)
                  .filter(java.util.Objects::nonNull)
                  .map(ends -> Duration.between(now, ends).toMillis() / 1_000.0)
                  .filter(seconds -> seconds > 0)
                  .toList();
          return new FiringAlert(
              key,
              sample.labels().getOrDefault("alertname", "unknown"),
              sample.label("name"),
              sample.label("rulegroup"),
              sample.label("severity"),
              sample.label("instance"),
              sample.timestamp(),
              !remaining.isEmpty(),
              remaining.size(),
              remaining.stream().max(Double::compare).orElse(null));
        })
        .sorted(ORDER)
        .toList();
  }

  /** {@code alertname:name:rulegroup:instance}, with {@code unknown} for a missing alertname. */
  static String key(Map<String, String> labels) {
    return String.join(
        ":",
        labels.getOrDefault("alertname", "unknown"),
        labels.getOrDefault("name", ""),
        labels.getOrDefault("rulegroup", ""),
        labels.getOrDefault("instance", ""));
  }
}
