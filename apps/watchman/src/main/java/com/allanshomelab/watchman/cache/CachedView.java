package com.allanshomelab.watchman.cache;

import com.allanshomelab.watchman.prometheus.PrometheusException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One view of the homelab, fetched in the background and served from memory, so a request never
 * waits on Prometheus. A failed refresh keeps the previous data and logs why.
 *
 * @param <T> one entry of the view
 */
public final class CachedView<T> {

  private static final Logger log = LoggerFactory.getLogger(CachedView.class);

  private final String name;
  private final Supplier<List<T>> fetch;
  private final AtomicReference<List<T>> data = new AtomicReference<>(List.of());

  /**
   * @param name what the view is, for logs
   * @param fetch reads the view from its source; may throw {@link PrometheusException}
   */
  public CachedView(String name, Supplier<List<T>> fetch) {
    this.name = name;
    this.fetch = fetch;
  }

  /** The most recent data. Empty until the first refresh succeeds. */
  public List<T> current() {
    return data.get();
  }

  /** Re-reads the source. On failure, keeps the previous data. */
  public void refresh() {
    try {
      var fresh = List.copyOf(fetch.get());
      var previous = data.getAndSet(fresh);
      log.info("{} refreshed: {} entries (was {})", name, fresh.size(), previous.size());
    } catch (PrometheusException e) {
      log.warn("{} refresh failed, keeping the previous {} entries", name, current().size(), e);
    }
  }
}
