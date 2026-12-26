{ config, lib, ... }:

let
  cfg = config.services.homelab.watchman;
in
{
  options.services.homelab.watchman = {
    enable = lib.mkEnableOption "homelab-watchman";

    image = lib.mkOption {
      type = lib.types.str;
    };

    port = lib.mkOption {
      type = lib.types.port;
      default = 8089;
    };

    environmentFile = lib.mkOption {
      type = lib.types.path;
      description = "Environment file for the homelab-watchman container.";
    };
  };

  config = lib.mkIf cfg.enable {
    virtualisation.oci-containers.backend = "podman";

    networking.firewall.allowedTCPPorts = [ cfg.port ];

    # The image is a Cloud Native Buildpacks (Paketo) build, not a
    # root-running compose service like most other containers here - it
    # runs as the fixed non-root UID 1002 / GID 1001 baked in by the
    # buildpack, with /workspace as its working directory. Volume
    # ownership and in-container paths both have to match that exactly,
    # or the app gets permission-denied writing its H2 db/metrics file.
    # data/ itself is created (and restored/backed up) by the
    # homelab.managedDirectories entry in profiles/homelab-watchman.
    systemd.tmpfiles.rules = [
      "d /var/lib/homelab-watchman 0755 1002 1001 -"
      "d /var/lib/homelab-watchman/metrics 0755 1002 1001 -"
    ];

    virtualisation.oci-containers.containers.watchman = {
      image = cfg.image;

      ports = [
        "${toString cfg.port}:8080"
      ];

      volumes = [
        "/var/lib/homelab-watchman/data:/workspace/data"
        "/var/lib/homelab-watchman/metrics:/workspace/metrics"
      ];

      environment = {
        SPRING_PROFILES_ACTIVE = "server";
        HOMELAB_WATCHMAN_SCHEDULE_CRON = "0 0 */6 * * *";
        # The repository keeps its infrastructure under infra/; watchman's
        # fixed paths (nixos/..., linux/...) are relative to this.
        HOMELAB_WATCHMAN_SCAN_ROOT = "infra";
      };

      environmentFiles = [
        cfg.environmentFile
      ];

      autoStart = true;
    };

    systemd.services.podman-watchman = {
      requires = [ "homelab-task-managed-state-restore.service" ];
      after = [ "homelab-task-managed-state-restore.service" ];
    };
  };
}
