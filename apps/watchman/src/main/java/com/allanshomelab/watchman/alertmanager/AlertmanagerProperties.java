package com.allanshomelab.watchman.alertmanager;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where Alertmanager is, and how long to wait for it.
 *
 * @param url base URL, e.g. {@code https://alertmanager.nixos.allanshomelab.com}
 * @param timeout connect and read timeout for each request
 */
@ConfigurationProperties("watchman.alertmanager")
public record AlertmanagerProperties(URI url, @DefaultValue("10s") Duration timeout) {}
