{ config, ... }:

{
  imports = [
    ../../modules/oci-containers/homelab-operator
  ];

  sops.secrets.homelab_operator_env = {
    sopsFile = ./homelab-operator.env;
    format = "dotenv";
    key = "";
  };

  services.homelab.operator = {
    enable = true;
    environmentFile = config.sops.secrets.homelab_operator_env.path;
    # watchman (profiles/homelab-watchman), through castor's Traefik.
    watchmanUrl = "https://watchman.nixos.allanshomelab.com";
    image = "docker.io/allanelewis/homelab-operator:1.0.3@sha256:f7ca6a871965527c9e62cddd9478808acae6b609c09f4bc3bfc745f03d1baf76";
  };
}
