# operator (apps/operator): the homelab's web UI. The container listens on
# 3000; castor's Traefik routes allanshomelab.com to this host's `port`.
{ config, lib, pkgs, ... }:

let
  cfg = config.services.homelab.operator;

  # watchman on this same host, if it's enabled here.
  localWatchman = config.services.homelab.watchman.enable or false;

  readinessUrl = "${lib.removeSuffix "/" cfg.watchmanUrl}/api/public/health/readiness";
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

    watchmanWaitSeconds = lib.mkOption {
      type = lib.types.ints.unsigned;
      default = 90;
      description = ''
        How long operator's start waits for watchman's readiness probe
        (`<watchmanUrl>/api/public/health/readiness`) to answer 200, so the
        first requests after a restart don't fail. After that it starts
        anyway: a broken watchman shouldn't keep the public page down.
        0 turns the wait off.
      '';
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

    systemd.services.podman-homelab-operator = lib.mkMerge [
      # On the same host, start (and restart) after watchman's container.
      (lib.mkIf localWatchman {
        after = [ "podman-homelab-watchman.service" ];
        wants = [ "podman-homelab-watchman.service" ];
      })

      # Then wait for watchman to be ready, wherever it runs.
      (lib.mkIf (cfg.watchmanWaitSeconds > 0) {
        # The oci-containers unit's own start timeout must cover the wait.
        serviceConfig.TimeoutStartSec = lib.mkForce (cfg.watchmanWaitSeconds + 120);
        preStart = lib.mkBefore ''
          deadline=$(( $(date +%s) + ${toString cfg.watchmanWaitSeconds} ))
          until ${pkgs.curl}/bin/curl --silent --fail --max-time 5 --output /dev/null ${lib.escapeShellArg readinessUrl}; do
            if [ "$(date +%s)" -ge "$deadline" ]; then
              echo "watchman isn't ready after ${toString cfg.watchmanWaitSeconds}s (${readinessUrl}); starting operator anyway"
              break
            fi
            sleep 2
          done
        '';
      })
    ];
  };
}
