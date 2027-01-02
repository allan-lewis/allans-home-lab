package com.allanshomelab.watchman.prometheus;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where Prometheus is, how long to wait for it, and how far back an instant query looks.
 *
 * @param url base URL, e.g. {@code http://castor.ip.allanshomelab.com:3072}
 * @param timeout connect and read timeout for each query
 * @param lookbackDelta how far back an instant query looks for each series' latest sample, sent as
 *     {@code lookback_delta}. Prometheus's default is 5m, which keeps a series that stopped (a
 *     renamed target, or a label change across a Prometheus restart) visible for 5 minutes. 1m is
 *     four 15s scrapes. Anything read through it must be updated at least that often: read slower
 *     recording rules with {@code last_over_time(...)}.
 */
@ConfigurationProperties("watchman.prometheus")
public record PrometheusProperties(
    URI url, @DefaultValue("10s") Duration timeout, @DefaultValue("1m") Duration lookbackDelta) {}
