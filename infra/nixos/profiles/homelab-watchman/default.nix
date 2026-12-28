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
    image = "docker.io/allanelewis/homelab-watchman:1.0.0@sha256:245c4a25ebae369168e5882f27c29c32481a6962a29ca06d50a72dd3b56fefbb";
  };
}
