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
    # Still the last homelab-dashboard image; the first homelab-operator
    # release replaces it (restructure Phase 3, release-operator).
    image = "allanelewis/homelab-dashboard:v2026.12.1@sha256:99ddbc03644d36000d61305d07765ad9bcf648e627b124bd5f7cc0b5803d3b18";
  };
}
