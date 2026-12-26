{ config, lib, ... }:

{
  sops.secrets.tailscale_authkey = {
    sopsFile = ./tailscale.yaml;
    key = "tailscale_authkey";
    # No custom path: one under /run/secrets lands inside sops-nix's
    # generation directory under a second name, so every switch logs
    # "removing secret: tailscale-authkey".
    owner = "root";
    group = "root";
    mode = "0400";
  };

  services.tailscale = {
    enable = true;
    authKeyFile = config.sops.secrets.tailscale_authkey.path;
    extraUpFlags = [
      "--accept-dns=true"
    ];
  };

  networking.firewall.trustedInterfaces =
    lib.mkIf config.services.tailscale.enable [ "tailscale0" ];
}