{ config, ... }:

{
  imports = [
    ../../modules/oci-containers/homelab-watchman
  ];

  sops.secrets.homelab_watchman_env = {
    sopsFile = ./homelab-watchman.env;
    format = "dotenv";
    key = "";
  };

  services.homelab.watchman = {
    enable = true;
    environmentFile = config.sops.secrets.homelab_watchman_env.path;
    image = "docker.io/allanelewis/homelab-watchman:1.1.1@sha256:cc5d0c5cfb1efb6add4c715f3a9f8294c3a566f3be9c38b1b8bd3ab651901abf";
  };
}
