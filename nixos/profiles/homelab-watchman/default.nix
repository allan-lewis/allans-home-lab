{ config, remoteBackupRoot, ... }:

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
    image = "docker.io/allanelewis/homelab-watchman:v2026.12.6@sha256:bef94fdcbbe0afba8ca6018602c6614b4fc46f7b0404ebbf30b2e12080b980a6";
  };

  # Only data/ (the H2 database) is managed; metrics/ is a regenerated
  # .prom file. Owner/group match the buildpack's fixed non-root UID/GID,
  # since restore chowns the tree to these.
  homelab.managedDirectories.entries = {
    homelab-watchman = {
      local = "/var/lib/homelab-watchman/data";
      remote = "${remoteBackupRoot}/homelab-watchman";
      restore = true;
      backup = true;
      owner = "1002";
      group = "1001";
      mode = "0755";
    };
  };
}
