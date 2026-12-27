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
    image = "docker.io/allanelewis/homelab-operator:1.0.1@sha256:558183cab9ed830be4a57987e7aba66687b893e1cd00accdf023bd014d98daf4";
  };
}
