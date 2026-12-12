{ lib, ... }:

{
  services.homelab.containers.homelab-metrics = {
    image = "docker.io/allanelewis/homelab-metrics:v2026.12.0@sha256:3cb556324319b52f9990d70191dbca080f722aabacebcd13c15d763bc6231737";

    port = 9102;

    environment = {
      ENABLE_NIXOS_METRICS = "true";
    };

    volumes = [
      "/nix/var/nix/profiles:/nix/var/nix/profiles:ro"
      "/run:/run:ro"
    ];

  };

  virtualisation.oci-containers.containers.homelab-metrics = {
    ports = lib.mkForce [];
    extraOptions = [
      "--network=host"
    ];
  };
}
