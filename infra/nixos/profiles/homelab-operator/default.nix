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
    image = "docker.io/allanelewis/homelab-operator:1.0.4@sha256:c74e918267d1a35215ba952426174441a891f86fc8ea1396414bda17cdb74207";
  };
}
