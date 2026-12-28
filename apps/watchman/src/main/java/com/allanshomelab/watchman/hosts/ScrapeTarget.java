package com.allanshomelab.watchman.hosts;

/**
 * One Prometheus scrape target and whether its last scrape worked, from {@code up}.
 *
 * @param instance the {@code instance} label, or {@code unknown}
 * @param job the {@code job} label, or {@code unknown}
 * @param target the {@code target} label, e.g. {@code 192.168.10.105:9102}
 * @param timestamp when Prometheus evaluated it, in Unix seconds
 * @param up whether the last scrape succeeded
 */
public record ScrapeTarget(
    String instance, String job, String target, double timestamp, boolean up) {}
