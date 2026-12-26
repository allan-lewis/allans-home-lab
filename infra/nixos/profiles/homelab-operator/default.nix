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
    image = "docker.io/allanelewis/homelab-operator:1.0.0@sha256:30369d3ff77252b574ec3e04c31e50b4451a0768deae08a4ec355a7ab654e368";
  };
}
