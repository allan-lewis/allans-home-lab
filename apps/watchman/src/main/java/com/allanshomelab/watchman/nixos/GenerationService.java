package com.allanshomelab.watchman.nixos;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Every NixOS host's generation state, from herald (see docs/contracts.md). */
@Service
public final class GenerationService {

  // nixos_system_info carries its state in labels, so a reboot or switch starts a new series. If
  // Prometheus restarts at the same time (a castor reboot or switch), the old series gets no
  // staleness marker and lingers for the lookback. timestamp() keeps the labels and gives each
  // series' last sample time, so only the newest per host is kept.
  static final String QUERY = "timestamp(nixos_system_info)";

  private final PrometheusClient prometheus;
  private final CachedView<NixosGeneration> view = new CachedView<>("generations", this::fetch);

  public GenerationService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  public List<NixosGeneration> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.generations.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<NixosGeneration> fetch() {
    var newestByHost = new LinkedHashMap<String, Sample>();
    for (var sample : prometheus.query(QUERY)) {
      newestByHost.merge(
          sample.label("instance"),
          sample,
          (kept, other) -> lastSampled(other) > lastSampled(kept) ? other : kept);
    }
    return newestByHost.values().stream()
        .map(sample ->
            new NixosGeneration(
                sample.label("instance"),
                "true".equals(sample.label("booted_is_current")),
                sample.label("booted_generation"),
                sample.label("current_generation"),
                sample.label("booted_version"),
                sample.label("current_version"),
                sample.label("booted_system"),
                sample.label("current_system")))
        .sorted(Comparator.comparing(NixosGeneration::instance))
        .toList();
  }

  /** The series' last sample time, in Unix seconds ({@code timestamp()}'s value). */
  private static double lastSampled(Sample sample) {
    var value = sample.number();
    return value == null ? 0 : value;
  }
}
