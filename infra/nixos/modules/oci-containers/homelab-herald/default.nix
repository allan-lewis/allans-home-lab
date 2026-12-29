{ lib, ... }:

# herald (apps/herald) on every NixOS host: public IP and NixOS generation
# metrics on port 9102, scraped by castor's Prometheus (job
# "homelab-metrics", kept from before the rename).
{
  services.homelab.containers.homelab-herald = {
    image = "docker.io/allanelewis/homelab-herald:1.0.1@sha256:df38b0eeaf648486deedee3be2574ca974f41a719c5e5ceb03c5a16dfc00e1c0";

    port = 9102;

    environment = {
      ENABLE_NIXOS_METRICS = "true";
    };

    # Read-only: herald only reads the generation symlinks.
    volumes = [
      "/nix/var/nix/profiles:/nix/var/nix/profiles:ro"
      "/run:/run:ro"
    ];
  };

  # Host network, so the public IP lookup and the port are the host's own.
  virtualisation.oci-containers.containers.homelab-herald = {
    ports = lib.mkForce [];
    extraOptions = [
      "--network=host"
    ];
  };
}
