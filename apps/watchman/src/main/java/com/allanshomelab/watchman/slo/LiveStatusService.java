package com.allanshomelab.watchman.slo;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the live state of every public Gatus check (those labelled {@code slo_public="true"}),
 * refreshed in the background so requests are answered from memory.
 */
@Service
public final class LiveStatusService {

  static final String CURRENT_QUERY = PublicChecks.QUERY;
  // A recording rule evaluated every 5m: see SloStatusService.HEADLINE_QUERY.
  static final String HOURLY_QUERY = "last_over_time(homelab_slo_1h[10m])";

  private final PrometheusClient prometheus;
  private final CachedView<LiveCheckStatus> view =
      new CachedView<>("live status", this::fetch, true);

  public LiveStatusService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  /** The most recent statuses, sorted by key. Empty until the first refresh succeeds. */
  public List<LiveCheckStatus> current() {
    return view.current();
  }

  /** Re-reads Prometheus. On failure, keeps the previous statuses and logs why. */
  @Scheduled(fixedDelayString = "${watchman.live-status.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<LiveCheckStatus> fetch() {
    var current = prometheus.query(CURRENT_QUERY);
    // homelab_slo_1h has no slo_* labels, so it can't be filtered to the public checks in PromQL.
    // It's one series per check, so reading it all and matching by key is cheap.
    var hourlyRatioByKey = PublicChecks.ratiosByKey(prometheus.query(HOURLY_QUERY));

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
}
