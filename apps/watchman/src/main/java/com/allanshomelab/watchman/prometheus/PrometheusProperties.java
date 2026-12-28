package com.allanshomelab.watchman.prometheus;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where Prometheus is, and how long to wait for it.
 *
 * @param url base URL, e.g. {@code http://castor.ip.allanshomelab.com:3072}
 * @param timeout connect and read timeout for each query
 */
@ConfigurationProperties("watchman.prometheus")
public record PrometheusProperties(URI url, @DefaultValue("10s") Duration timeout) {}
