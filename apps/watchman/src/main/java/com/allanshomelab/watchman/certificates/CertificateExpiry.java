package com.allanshomelab.watchman.certificates;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * How long until one Gatus-checked endpoint's TLS certificate expires.
 *
 * @param key the Gatus endpoint key
 * @param name the Gatus endpoint name
 * @param group the Gatus group
 * @param instance the Gatus instance that checked it
 * @param target where Gatus scraped it from
 * @param certExpirySeconds seconds until the certificate expires
 */
public record CertificateExpiry(
    String key,
    String name,
    String group,
    String instance,
    String target,
    @JsonProperty("cert_expiry_seconds") @Nullable Double certExpirySeconds) {}
