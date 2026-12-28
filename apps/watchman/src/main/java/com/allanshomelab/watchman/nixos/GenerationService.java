package com.allanshomelab.watchman.nixos;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import java.util.Comparator;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Every NixOS host's generation state, from herald (see docs/contracts.md). */
@Service
public final class GenerationService {

  static final String QUERY = "nixos_system_info";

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
    return prometheus.query(QUERY).stream()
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
}
