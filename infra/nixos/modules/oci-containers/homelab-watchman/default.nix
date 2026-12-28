# watchman (apps/watchman): the homelab's API. It gathers operations data
# from Prometheus and Alertmanager, and checks every non-public call's
# Authentik token. operator forwards all of its /api calls here.
{ config, lib, ... }:

let
  cfg = config.services.homelab.watchman;
in
{
  options.services.homelab.watchman = {
    enable = lib.mkEnableOption "watchman, the homelab API";

    image = lib.mkOption {
      type = lib.types.str;
    };

    port = lib.mkOption {
      type = lib.types.port;
      default = 9204;
      description = "Host port for the container's 9204.";
    };

    environmentFile = lib.mkOption {
      type = lib.types.path;
      description = ''
        Environment file with WATCHMAN_AUTH_ISSUER_URI and WATCHMAN_AUTH_AUDIENCES:
        the issuer and client ID of operator's Authentik application.
      '';
    };
  };

  config = lib.mkIf cfg.enable {
    virtualisation.oci-containers.backend = "podman";

    virtualisation.oci-containers.containers.homelab-watchman = {
      image = cfg.image;

      ports = [
        "${toString cfg.port}:9204"
      ];

      environmentFiles = [
        cfg.environmentFile
      ];

      autoStart = true;
    };
  };
}
