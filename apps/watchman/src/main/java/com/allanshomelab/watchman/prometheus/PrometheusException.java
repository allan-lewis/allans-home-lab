package com.allanshomelab.watchman.prometheus;

/** Prometheus couldn't be reached, or didn't answer a query successfully. */
public class PrometheusException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public PrometheusException(String message, Throwable cause) {
    super(message, cause);
  }
}
