package com.allanshomelab.watchman.slo;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import com.allanshomelab.watchman.prometheus.PrometheusException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the live state of every public Gatus check (those labelled {@code slo_public="true"}),
 * refreshed in the background so requests are answered from memory.
 */
@Service
public class LiveStatusService {

  static final String CURRENT_QUERY = "gatus_results_endpoint_success{slo_public=\"true\"}";
  static final String HOURLY_QUERY = "homelab_slo_1h";

  private static final Logger log = LoggerFactory.getLogger(LiveStatusService.class);

  private final PrometheusClient prometheus;
  private final AtomicReference<List<LiveCheckStatus>> cache = new AtomicReference<>(List.of());

  public LiveStatusService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  /** The most recent statuses, sorted by key. Empty until the first refresh succeeds. */
  public List<LiveCheckStatus> current() {
    return cache.get();
  }

  /** Re-reads Prometheus. On failure, keeps the previous statuses and logs why. */
  @Scheduled(fixedDelayString = "${watchman.live-status.refresh-interval:30s}")
  public void refresh() {
    try {
      var statuses = fetch();
      var previous = cache.getAndSet(statuses);
      log.info("live status refreshed: {} checks (was {})", statuses.size(), previous.size());
    } catch (PrometheusException e) {
      log.warn("live status refresh failed, keeping the previous {} checks", current().size(), e);
    }
  }

  List<LiveCheckStatus> fetch() {
    var current = prometheus.query(CURRENT_QUERY);
    // homelab_slo_1h has no slo_* labels, so it can't be filtered to the public checks in PromQL.
    // It's one series per check, so reading it all and matching by key is cheap.
    var hourlyRatioByKey = ratiosByKey(prometheus.query(HOURLY_QUERY));

    return current.stream()
        .filter(sample -> sample.labels().containsKey("key"))
        .map(sample -> status(sample, hourlyRatioByKey))
        .sorted(Comparator.comparing(LiveCheckStatus::key))
        .toList();
  }

  private static LiveCheckStatus status(Sample sample, Map<String, Double> hourlyRatioByKey) {
    var key = sample.labels().get("key");
    LiveState state;
    if (!"1".equals(sample.value())) {
      state = LiveState.DOWN;
    } else if (hourlyRatioByKey.getOrDefault(key, 1.0) < 1.0) {
      state = LiveState.UNSTABLE;
    } else {
      state = LiveState.HEALTHY;
    }
    return new LiveCheckStatus(key, state);
  }

  private static Map<String, Double> ratiosByKey(List<Sample> samples) {
    var ratios = new HashMap<String, Double>();
    for (var sample : samples) {
      var key = sample.labels().get("key");
      if (key == null) {
        continue;
      }
      try {
        ratios.put(key, Double.parseDouble(sample.value()));
      } catch (NumberFormatException e) {
        // Unparseable: the check counts as having no hourly data.
      }
    }
    return ratios;
  }
}
