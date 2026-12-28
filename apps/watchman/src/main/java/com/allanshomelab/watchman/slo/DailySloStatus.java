package com.allanshomelab.watchman.slo;

import org.jspecify.annotations.Nullable;

/**
 * One day of a check's SLO grid.
 *
 * @param date the UTC day, as {@code YYYY-MM-DD}
 * @param pct that day's success ratio (0–1), or {@code null} with no data
 */
public record DailySloStatus(String date, @Nullable Double pct) {}
