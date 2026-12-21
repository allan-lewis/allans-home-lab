{ config, ... }:

{
  imports = [
    ../../modules/oci-containers/homelab-watchman
  ];

  sops.secrets."homelab_watchman/ai_api_key" = {
    sopsFile = ./homelab-watchman.yaml;
    owner = "root";
    group = "root";
    mode = "0400";
  };

  sops.secrets."homelab_watchman/github_token" = {
    sopsFile = ./homelab-watchman.yaml;
    owner = "root";
    group = "root";
    mode = "0400";
  };

  sops.templates."homelab-watchman.env" = {
    owner = "root";
    group = "root";
    mode = "0400";
    content = ''
      HOMELAB_WATCHMAN_AI_API_KEY=${config.sops.placeholder."homelab_watchman/ai_api_key"}
      HOMELAB_WATCHMAN_GITHUB_TOKEN=${config.sops.placeholder."homelab_watchman/github_token"}
    '';
  };

  services.homelab.watchman = {
    enable = true;
    environmentFile = config.sops.templates."homelab-watchman.env".path;
    image = "docker.io/allanelewis/homelab-watchman:v2026.12.3@sha256:bd064c386984fb1d602a43aad7dade53d6735169a05fd9018da12f228abbe1e5";
  };
}
