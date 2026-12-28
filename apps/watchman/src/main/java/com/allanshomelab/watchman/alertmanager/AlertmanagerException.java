package com.allanshomelab.watchman.alertmanager;

import com.allanshomelab.watchman.cache.DataSourceException;

/** Alertmanager couldn't be reached, or gave an unusable answer. */
public class AlertmanagerException extends DataSourceException {

  private static final long serialVersionUID = 1L;

  public AlertmanagerException(String message, Throwable cause) {
    super(message, cause);
  }
}
