package com.allanshomelab.watchman.alerts;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * A Prometheus alert that's firing now, and whether Alertmanager has it silenced.
 *
 * @param key {@code alertname:name:rulegroup:instance}, which matches it to Alertmanager's copy
 * @param alertname the alert rule, or {@code unknown}
 * @param name the {@code name} label, if any
 * @param rulegroup the rule group
 * @param severity the {@code severity} label
 * @param instance the {@code instance} label
 * @param timestamp when Prometheus evaluated it, in Unix seconds
 * @param silenced whether at least one active, unexpired silence covers it
 * @param silenceCount how many active, unexpired silences cover it
 * @param longestSilenceRemainingSeconds seconds until the last of those silences ends, or {@code
 *     null} if none
 */
public record FiringAlert(
    String key,
    String alertname,
    String name,
    String rulegroup,
    String severity,
    String instance,
    double timestamp,
    boolean silenced,
    @JsonProperty("silence_count") int silenceCount,
    @JsonProperty("longest_silence_remaining_seconds")
        @Nullable Double longestSilenceRemainingSeconds) {}
