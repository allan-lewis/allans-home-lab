package com.allanshomelab.watchman.cache;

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
  private final boolean holdOneEmpty;
  private final AtomicReference<List<T>> data = new AtomicReference<>(List.of());
  private boolean heldEmpty;

  /**
   * @param name what the view is, for logs
   * @param fetch reads the view from its source; may throw {@link DataSourceException}
   */
  public CachedView(String name, Supplier<List<T>> fetch) {
    this(name, fetch, false);
  }

  /**
   * @param name what the view is, for logs
   * @param fetch reads the view from its source; may throw {@link DataSourceException}
   * @param holdOneEmpty if an empty result follows a non-empty one, keep the previous data for that
   *     one refresh; an empty result twice in a row is accepted. For views that should never be
   *     briefly empty, such as the public status page.
   */
  public CachedView(String name, Supplier<List<T>> fetch, boolean holdOneEmpty) {
    this.name = name;
    this.fetch = fetch;
    this.holdOneEmpty = holdOneEmpty;
  }

  /** The most recent data. Empty until the first refresh succeeds. */
  public List<T> current() {
    return data.get();
  }

  /** Re-reads the source. On failure, keeps the previous data. Refreshes run one at a time. */
  public synchronized void refresh() {
    try {
      var fresh = List.copyOf(fetch.get());
      if (holdOneEmpty && fresh.isEmpty() && !current().isEmpty() && !heldEmpty) {
        heldEmpty = true;
        log.warn(
            "{} refresh found nothing, keeping the previous {} entries until the next one",
            name,
            current().size());
        return;
      }
      heldEmpty = false;
      var previous = data.getAndSet(fresh);
      log.info("{} refreshed: {} entries (was {})", name, fresh.size(), previous.size());
    } catch (DataSourceException e) {
      log.warn("{} refresh failed, keeping the previous {} entries", name, current().size(), e);
    }
  }
}
