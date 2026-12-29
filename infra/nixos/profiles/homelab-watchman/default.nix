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
    image = "docker.io/allanelewis/homelab-watchman:1.1.0@sha256:73d97ca4f3dcc96596a595c9d49e8d3be5aba999485002bca19e807a71665980";
  };
}
