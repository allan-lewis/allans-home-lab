package com.allanshomelab.watchman.slo;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The 28-day SLO of one public Gatus check, for the status page.
 *
 * @param key the Gatus endpoint key
 * @param name display name: {@code slo_name}, else the Gatus name
 * @param group the Gatus group
 * @param pct28d success ratio (0–1) over the last 28 days, or {@code null} with no data
 * @param daily one entry per UTC day, oldest first; empty if Prometheus had no daily series
 * @param sloDesc the {@code slo_desc} label, if set
 * @param sloUrl the {@code slo_url} label, if set
 */
public record SloCheckStatus(
    String key,
    String name,
    String group,
    @JsonProperty("pct_28d") @Nullable Double pct28d,
    List<DailySloStatus> daily,
    @JsonProperty("slo_desc") @Nullable String sloDesc,
    @JsonProperty("slo_url") @Nullable String sloUrl) {}
