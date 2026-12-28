package com.allanshomelab.watchman.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TaskServiceTests {

  @Test
  void friendlyNamesTitleCaseEachWord() {
    assertThat(TaskService.friendlyName("dev_checkouts_sync")).isEqualTo("Dev Checkouts Sync");
    assertThat(TaskService.friendlyName("_managed__state_")).isEqualTo("Managed State");
    assertThat(TaskService.friendlyName("backup")).isEqualTo("Backup");
    assertThat(TaskService.friendlyName("")).isEmpty();
  }

  @Test
  void sortsByHostThenName() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(TaskService.QUERY))
        .thenReturn(
            List.of(
                new Sample(Map.of("instance", "pollux", "task", "backup"), "0.2"),
                new Sample(Map.of("instance", "castor", "task", "zfs_scrub"), "0.5"),
                new Sample(Map.of("instance", "castor", "task", "acme_renew"), "1.4")));

    assertThat(new TaskService(prometheus).fetch())
        .containsExactly(
            new HomelabTask("castor", "Acme Renew", 1.4),
            new HomelabTask("castor", "Zfs Scrub", 0.5),
            new HomelabTask("pollux", "Backup", 0.2));
  }
}
