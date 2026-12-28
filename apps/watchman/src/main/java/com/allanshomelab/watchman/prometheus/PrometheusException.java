package com.allanshomelab.watchman.prometheus;

import com.allanshomelab.watchman.cache.DataSourceException;

/** Prometheus couldn't be reached, or didn't answer a query successfully. */
public class PrometheusException extends DataSourceException {

  private static final long serialVersionUID = 1L;

  public PrometheusException(String message, Throwable cause) {
    super(message, cause);
  }
}
