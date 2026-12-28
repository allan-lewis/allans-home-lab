package com.allanshomelab.watchman.tasks;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * How overdue one scheduled task is.
 *
 * @param instance the host it runs on
 * @param name its display name, from the {@code task} label (e.g. {@code dev_checkouts_sync} ->
 *     {@code Dev Checkouts Sync})
 * @param ageRatio time since its last success divided by its allowed age: below 1 is on time
 */
public record HomelabTask(
    String instance, String name, @JsonProperty("age_ratio") @Nullable Double ageRatio) {}
