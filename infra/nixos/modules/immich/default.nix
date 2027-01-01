{ config, lib, pkgs, ... }:

let
  cfg = config.services.homelab.immichCompose;

  composeUrl =
    if cfg.composeUrl != null then
      cfg.composeUrl
    else
      "https://github.com/immich-app/immich/releases/download/${cfg.version}/docker-compose.yml";

  # Layered over upstream's compose file when databaseImage is set, so the
  # database can stay on (or move to) an image other than upstream's default.
  overrideFile = pkgs.writeText "immich-compose-override.yml" (builtins.toJSON {
    services.database.image = cfg.databaseImage;
  });

  composeFiles =
    "-f ${cfg.appDir}/docker-compose.yml"
    + lib.optionalString (cfg.databaseImage != null) " -f ${overrideFile}";
in
{
  imports = [
    ../docker
  ];

  options.services.homelab.immichCompose = {
    enable = lib.mkEnableOption "Immich via upstream Docker Compose";

    appName = lib.mkOption {
      type = lib.types.str;
      default = "immich";
    };

    appDir = lib.mkOption {
      type = lib.types.str;
      default = "/opt/docker-compose/immich";
    };

    version = lib.mkOption {
      type = lib.types.str;
    };

    composeUrl = lib.mkOption {
      type = lib.types.nullOr lib.types.str;
      default = null;
      example = "https://github.com/immich-app/immich/releases/download/v1.132.3/docker-compose.yml";
    };

    databaseImage = lib.mkOption {
      type = lib.types.nullOr lib.types.str;
      default = null;
      example = "ghcr.io/immich-app/postgres:14-vectorchord0.4.3-pgvectors0.2.0";
      description = ''
        Overrides the database service's image from upstream's compose file.
        Null uses upstream's. Used to stage a Postgres major upgrade apart
        from an Immich upgrade.
      '';
    };

    environmentFile = lib.mkOption {
      type = lib.types.nullOr lib.types.path;
      default = null;
      description = "Environment file for the Immich Docker Compose stack.";
    };

    openFirewall = lib.mkOption {
      type = lib.types.bool;
      default = true;
    };

    port = lib.mkOption {
      type = lib.types.port;
      default = 2283;
    };
  };

  config = lib.mkIf cfg.enable {
    assertions = [
      {
        assertion = cfg.environmentFile != null;
        message = "services.homelab.immichCompose.environmentFile must be set when Immich is enabled.";
      }
    ];

    virtualisation.docker.enable = true;

    users.users.lab.extraGroups = [ "docker" ];

    systemd.tmpfiles.rules = [
      "d ${cfg.appDir} 0750 root root -"
    ];

    networking.firewall.allowedTCPPorts =
      lib.mkIf cfg.openFirewall [ cfg.port ];

    systemd.services.immich-compose = {
      description = "Immich Docker Compose stack";
      wantedBy = [ "multi-user.target" ];
      after = [ "docker.service" "network-online.target" ];
      wants = [ "docker.service" "network-online.target" ];
      restartIfChanged = true;

      path = with pkgs; [
        docker-compose
        curl
        coreutils
      ];

      serviceConfig = {
        Type = "oneshot";
        RemainAfterExit = true;
        WorkingDirectory = cfg.appDir;
        # Guards against transient DNS/network failures in preStart's curl at boot.
        Restart = "on-failure";
        RestartSec = "5s";
      };

      preStart = ''
        install -d -m 0750 ${cfg.appDir}
        curl -fsSL ${lib.escapeShellArg composeUrl} -o ${cfg.appDir}/docker-compose.yml
        install -m 0400 ${cfg.environmentFile} ${cfg.appDir}/.env
      '';

      script = ''
        docker-compose ${composeFiles} pull
        docker-compose ${composeFiles} up -d
      '';

      preStop = ''
        docker-compose ${composeFiles} down
      '';
    };
  };
}
