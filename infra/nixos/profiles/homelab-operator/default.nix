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
    image = "docker.io/allanelewis/homelab-operator:1.0.2@sha256:cb53addfa12404fc2b5078a925735c2b166dbc3cd4514ce655e5895642e53bf8";
  };
}
