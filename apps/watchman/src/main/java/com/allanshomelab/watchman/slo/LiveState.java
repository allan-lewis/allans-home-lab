package com.allanshomelab.watchman.slo;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/** A public check's state right now. */
public enum LiveState {
  /** Passing now, and every result in the last hour passed. */
  HEALTHY,
  /** Passing now, but at least one result in the last hour failed. */
  UNSTABLE,
  /** Failing now. */
  DOWN;

  @JsonValue
  String json() {
    return name().toLowerCase(Locale.ROOT);
  }
}
