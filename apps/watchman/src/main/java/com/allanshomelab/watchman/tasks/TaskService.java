package com.allanshomelab.watchman.tasks;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Every scheduled task's age against its allowance, from the {@code homelab_task_*} metrics (see
 * docs/contracts.md).
 */
@Service
public final class TaskService {

  static final String QUERY =
      "(time() - homelab_task_last_success_unix)"
          + " / on(task) group_left homelab_task_allowed_age_seconds";

  private final PrometheusClient prometheus;
  private final CachedView<HomelabTask> view = new CachedView<>("tasks", this::fetch);

  public TaskService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  public List<HomelabTask> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.tasks.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<HomelabTask> fetch() {
    return prometheus.query(QUERY).stream()
        .map(sample ->
            new HomelabTask(
                sample.label("instance"), friendlyName(sample.label("task")), sample.number()))
        .sorted(Comparator.comparing(HomelabTask::instance).thenComparing(HomelabTask::name))
        .toList();
  }

  /** {@code dev_checkouts_sync} becomes {@code Dev Checkouts Sync}. */
  static String friendlyName(String task) {
    return Arrays.stream(task.split("_"))
        .filter(part -> !part.isEmpty())
        .map(part ->
            part.substring(0, part.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT)
                + part.substring(part.offsetByCodePoints(0, 1)))
        .collect(Collectors.joining(" "));
  }
}
