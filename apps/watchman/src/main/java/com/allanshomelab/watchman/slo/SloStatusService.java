package com.allanshomelab.watchman.slo;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.RangeSeries;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the 28-day SLO of every public Gatus check: a headline ratio from {@code homelab_slo_28d},
 * and a daily grid from {@code gatus_results_total}. The data moves at daily granularity, so it
 * refreshes much less often than live status.
 */
@Service
public final class SloStatusService {

  static final int WINDOW_DAYS = 28;
  // homelab_slo_28d is a recording rule evaluated every 5m. Read on its own, it's missing for the
  // second or so of each run (the last sample has left the lookback, and the new one isn't
  // written yet), and entirely under watchman's short lookback. last_over_time over two runs
  // always finds it.
  static final String HEADLINE_QUERY = "last_over_time(homelab_slo_28d[10m])";
  // Every check, not just the public ones: filtering by key in Java avoids building a PromQL
  // regex out of keys full of metacharacters.
  static final String DAILY_QUERY =
      "sum by (key, name, group) (increase(gatus_results_total{success=\"true\"}[1d]))"
          + " / sum by (key, name, group) (increase(gatus_results_total[1d]))";

  private final PrometheusClient prometheus;
  private final Clock clock;
  private final CachedView<SloCheckStatus> view = new CachedView<>("slo status", this::fetch, true);

  @Autowired
  public SloStatusService(PrometheusClient prometheus) {
    this(prometheus, Clock.systemUTC());
  }

  SloStatusService(PrometheusClient prometheus, Clock clock) {
    this.prometheus = prometheus;
    this.clock = clock;
  }

  /** The most recent statuses, sorted by name. Empty until the first refresh succeeds. */
  public List<SloCheckStatus> current() {
    return view.current();
  }

  /**
   * Re-reads Prometheus. On failure, keeps the previous statuses and logs why. A single empty
   * result after a non-empty one is held over too.
   */
  @Scheduled(fixedDelayString = "${watchman.slo-status.refresh-interval:5m}")
  public void refresh() {
    view.refresh();
  }

  List<SloCheckStatus> fetch() {
    var metaByKey = new HashMap<String, Map<String, String>>();
    for (var sample : prometheus.query(PublicChecks.QUERY)) {
      var key = sample.labels().get("key");
      if (key != null) {
        metaByKey.put(key, sample.labels());
      }
    }
    if (metaByKey.isEmpty()) {
      return List.of();
    }

    var now = clock.instant();
    var dailyByKey = dailyByKey(now);

    var checks = new LinkedHashMap<String, SloCheckStatus>();
    for (Sample headline : prometheus.query(HEADLINE_QUERY)) {
      var key = headline.labels().get("key");
      var meta = key == null ? null : metaByKey.get(key);
      if (meta == null) {
        continue;
      }
      var name = PublicChecks.label(meta, "slo_name");
      if (name == null) {
        name = headline.labels().getOrDefault("name", "");
      }
      checks.put(
          key,
          new SloCheckStatus(
              key,
              name,
              headline.labels().getOrDefault("group", ""),
              PublicChecks.ratio(headline.value()),
              dailyByKey.getOrDefault(key, List.of()),
              PublicChecks.label(meta, "slo_desc"),
              PublicChecks.label(meta, "slo_url")));
    }

    return checks.values().stream().sorted(Comparator.comparing(SloCheckStatus::name)).toList();
  }

  /** One {@link #WINDOW_DAYS}-entry grid per key, ending today (UTC), oldest first. */
  private Map<String, List<DailySloStatus>> dailyByKey(Instant now) {
    var series =
        prometheus.queryRange(
            DAILY_QUERY, now.minus(Duration.ofDays(WINDOW_DAYS)), now, Duration.ofDays(1));

    var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
    var grids = new HashMap<String, List<DailySloStatus>>();
    for (RangeSeries s : series) {
      var key = s.labels().get("key");
      if (key == null) {
        continue;
      }
      var ratioByDate = new HashMap<LocalDate, Double>();
      for (var point : s.points()) {
        var ratio = PublicChecks.ratio(point.value());
        if (ratio != null) {
          ratioByDate.put(LocalDate.ofInstant(point.time(), ZoneOffset.UTC), ratio);
        }
      }
      var grid = new ArrayList<DailySloStatus>(WINDOW_DAYS);
      for (int daysAgo = WINDOW_DAYS - 1; daysAgo >= 0; daysAgo--) {
        var date = today.minusDays(daysAgo);
        grid.add(new DailySloStatus(date.toString(), ratioByDate.get(date)));
      }
      grids.put(key, List.copyOf(grid));
    }
    return grids;
  }
}
