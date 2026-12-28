# operator (apps/operator): the homelab's web UI. The container listens on
# 3000; castor's Traefik routes allanshomelab.com to this host's `port`.
{ config, lib, ... }:

let
  cfg = config.services.homelab.operator;
in
{
  options.services.homelab.operator = {
    enable = lib.mkEnableOption "operator, the homelab web UI";

    image = lib.mkOption {
      type = lib.types.str;
    };

    port = lib.mkOption {
      type = lib.types.port;
      default = 8976;
      description = "Host port for the container's 3000.";
    };

    environmentFile = lib.mkOption {
      type = lib.types.path;
      description = "Environment file with operator's Authentik HOMELAB_DASHBOARD_* settings.";
    };

    watchmanUrl = lib.mkOption {
      type = lib.types.str;
      description = "Base URL operator forwards every /api call to (HOMELAB_DASHBOARD_WATCHMAN_URL).";
    };
  };

  config = lib.mkIf cfg.enable {
    virtualisation.oci-containers.backend = "podman";

    virtualisation.oci-containers.containers.homelab-operator = {
      image = cfg.image;

      ports = [
        "${toString cfg.port}:3000"
      ];

      environmentFiles = [
        cfg.environmentFile
      ];

      environment = {
        HOMELAB_DASHBOARD_WATCHMAN_URL = cfg.watchmanUrl;
      };

      autoStart = true;
    };
  };
}
