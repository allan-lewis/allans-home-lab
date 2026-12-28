package com.allanshomelab.watchman.hosts;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * One host, as Gatus pings it, with its addresses.
 *
 * @param hostname the host, from the first word of the Gatus check's name, lower-cased
 * @param persona the text in parentheses in the Gatus check's name, e.g. {@code Applications}
 * @param ipAddress the host part of its first Prometheus scrape target, or {@code ""}
 * @param publicIp the public IP herald reports for it, or {@code ""}
 * @param status whether Gatus reaches it now
 * @param timestamp when Prometheus evaluated the Gatus result, in Unix seconds
 */
public record HostStatus(
    String hostname,
    String persona,
    @JsonProperty("ip_address") String ipAddress,
    @JsonProperty("public_ip") String publicIp,
    State status,
    double timestamp) {

  /** Whether Gatus reaches the host. */
  public enum State {
    UP,
    DOWN;

    @JsonValue
    String json() {
      return name().toLowerCase(Locale.ROOT);
    }
  }
}
