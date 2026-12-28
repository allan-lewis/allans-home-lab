package com.allanshomelab.watchman.hosts;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import java.util.Comparator;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Every Prometheus scrape target and whether it's up. */
@Service
public final class ScrapeTargetService {

  static final String QUERY = "up";

  /** By instance, then job, then target. */
  static final Comparator<ScrapeTarget> ORDER =
      Comparator.comparing(ScrapeTarget::instance)
          .thenComparing(ScrapeTarget::job)
          .thenComparing(ScrapeTarget::target);

  private final PrometheusClient prometheus;
  private final CachedView<ScrapeTarget> view = new CachedView<>("scrape targets", this::fetch);

  public ScrapeTargetService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  public List<ScrapeTarget> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.scrape-targets.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<ScrapeTarget> fetch() {
    return read(prometheus);
  }

  /** Reads and sorts every scrape target. Shared with {@link HostService}. */
  static List<ScrapeTarget> read(PrometheusClient prometheus) {
    return prometheus.query(QUERY).stream()
        .map(sample ->
            new ScrapeTarget(
                sample.labels().getOrDefault("instance", "unknown"),
                sample.labels().getOrDefault("job", "unknown"),
                sample.label("target"),
                sample.timestamp(),
                "1".equals(sample.value())))
        .sorted(ORDER)
        .toList();
  }
}
