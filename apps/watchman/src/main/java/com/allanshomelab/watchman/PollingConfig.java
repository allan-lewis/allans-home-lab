package com.allanshomelab.watchman;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Runs the background refreshes that keep watchman's caches warm. Tests turn it off with {@code
 * watchman.polling.enabled=false} and drive the refreshes themselves.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
    name = "watchman.polling.enabled",
    havingValue = "true",
    matchIfMissing = true)
class PollingConfig {}
