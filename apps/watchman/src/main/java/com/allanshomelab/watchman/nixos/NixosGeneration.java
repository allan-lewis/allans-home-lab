package com.allanshomelab.watchman.nixos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One NixOS host's current and booted system, from herald's {@code nixos_system_info}.
 *
 * @param instance the host
 * @param bootedIsCurrent whether it runs the system it booted (no reboot pending)
 * @param bootedGeneration the booted system's generation number
 * @param currentGeneration the active system's generation number
 * @param bootedVersion the booted NixOS version
 * @param currentVersion the active NixOS version
 * @param bootedSystem the booted system's store path
 * @param currentSystem the active system's store path
 */
public record NixosGeneration(
    String instance,
    @JsonProperty("booted_is_current") boolean bootedIsCurrent,
    @JsonProperty("booted_generation") String bootedGeneration,
    @JsonProperty("current_generation") String currentGeneration,
    @JsonProperty("booted_version") String bootedVersion,
    @JsonProperty("current_version") String currentVersion,
    @JsonProperty("booted_system") String bootedSystem,
    @JsonProperty("current_system") String currentSystem) {}
