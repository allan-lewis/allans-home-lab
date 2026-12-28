package com.allanshomelab.watchman.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.allanshomelab.watchman.prometheus.PrometheusException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CachedViewTests {

  @Test
  void isEmptyUntilTheFirstRefresh() {
    assertThat(new CachedView<String>("test", () -> List.of("a")).current()).isEmpty();
  }

  @Test
  void aRefreshReplacesTheData() {
    var calls = new AtomicInteger();
    var view = new CachedView<>("test", () -> List.of("call " + calls.incrementAndGet()));

    view.refresh();
    view.refresh();

    assertThat(view.current()).containsExactly("call 2");
  }

  @Test
  void aFailedRefreshKeepsThePreviousData() {
    var fail = new boolean[] {false};
    var view =
        new CachedView<>(
            "test",
            () -> {
              if (fail[0]) {
                throw new PrometheusException("down", null);
              }
              return List.of("good");
            });

    view.refresh();
    fail[0] = true;
    view.refresh();

    assertThat(view.current()).containsExactly("good");
  }

  @Test
  void servesACopySoTheSourceCantChangeIt() {
    var source = new ArrayList<>(List.of("a"));
    var view = new CachedView<>("test", () -> source);

    view.refresh();
    source.add("b");

    assertThat(view.current()).containsExactly("a");
  }
}
