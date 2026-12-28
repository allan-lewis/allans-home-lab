package com.allanshomelab.watchman.slo;

/**
 * The live state of one public Gatus check.
 *
 * @param key the Gatus endpoint key, e.g. {@code sites-(allan's-home-lab)_authentik}
 * @param state its state right now
 */
public record LiveCheckStatus(String key, LiveState state) {}
