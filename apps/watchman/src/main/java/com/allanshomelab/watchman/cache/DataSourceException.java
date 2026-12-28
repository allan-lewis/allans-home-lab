package com.allanshomelab.watchman.cache;

/** A data source (Prometheus, Alertmanager) couldn't be reached, or gave an unusable answer. */
public class DataSourceException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public DataSourceException(String message, Throwable cause) {
    super(message, cause);
  }
}
