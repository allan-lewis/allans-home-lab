{ lib, ... }:

# herald (apps/herald) on every NixOS host: public IP and NixOS generation
# metrics on port 9102, scraped by castor's Prometheus (job
# "homelab-metrics", kept from before the rename).
{
  services.homelab.containers.homelab-herald = {
    image = "docker.io/allanelewis/homelab-herald:1.0.0@sha256:f81a9e42dd8a0fc8f63020b3d62f77ff7185d63649a8aaf829f222b1ba838f51";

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
