{ dopplerConfig, dopplerProject, dopplerTokenKey, pkgs, ... }:

let
  #: fine-grained GitHub token for the gh CLI, decrypted by sops-nix (never in /nix/store)
  ghTokenFile = "/var/lib/homelab-secrets/github/gh_token";

  #: gh, wrapped to read GH_TOKEN from the sops-managed file unless it's already set
  ghWithToken = pkgs.symlinkJoin {
    name = "gh-with-token";
    paths = [ pkgs.gh ];
    nativeBuildInputs = [ pkgs.makeWrapper ];
    # symlinkJoin doesn't carry over gh's meta, so without this lib.getExe
    # (used by home-manager's gh module) guesses bin/gh-with-token, which
    # doesn't exist.
    meta.mainProgram = "gh";
    postBuild = ''
      wrapProgram $out/bin/gh \
        --run 'if [ -z "''${GH_TOKEN:-}" ] && [ -r ${ghTokenFile} ]; then export GH_TOKEN="$(< ${ghTokenFile})"; fi'
    '';
  };
in
{
  imports = [
    ../../modules/aws
    ../../modules/docker
    ../../modules/doppler
    ../../modules/java
    ../../modules/rust
  ];

  #: open firewall ports for local development
  networking.firewall.allowedTCPPorts = [
    3000 # homelab-dashboard
    9203 # herald (dev port; see apps/herald)
  ];

  homelab.sshKeyForLabUser = true;

  #: enable aws for the lab user
  homelab.awsCredentialsForLabUser = true;

  #: install system packages
  environment.systemPackages = with pkgs; [
    air
    ansible
    clang
    claude-code
    gnumake
    go
    guestfs-tools
    just
    libguestfs
    packer
    sops
    terraform
    uv
  ];

  #: ensure that source code is up-to-date every hour
  services.homelab.devCheckouts = {
    enable = true;

    schedule = "hourly";

    rootDir = "/home/lab/src";

    user = "lab";

    repos = [
      {
        repo = "git@github.com:allan-lewis/allans-home-lab.git";
        dest = "allans-home-lab";
        version = "main";
      }
      {
        repo = "git@github.com:allan-lewis/homelab-dashboard.git";
        dest = "homelab-dashboard";
        version = "main";
      }
      {
        repo = "git@github.com:allan-lewis/homelab-metrics.git";
        dest = "homelab-metrics";
        version = "main";
      }
      {
        repo = "git@github.com:allan-lewis/homelab-watchman.git";
        dest = "homelab-watchman";
        version = "main";
      }
    ];
  };

  #: ensure that source code is checked out after any switch
  systemd.targets.devCheckoutsReactivation = {
    description = "Sync development checkouts during NixOS reactivation";

    wantedBy = [ "sysinit-reactivation.target" ];
    before = [ "sysinit-reactivation.target" ];

    wants = [ "homelab-task-dev_checkouts_sync.service" ];
    after = [ "homelab-task-dev_checkouts_sync.service" ];
  };

  #: setup the lab user to be able to commit to github
  home-manager.users.lab = { ... }: {
    programs.git = {
      enable = true;
      settings = {
        user = {
          name = "Allan Lewis";
          email = "allan.e.lewis@gmail.com";
        };
      };
    };

    #: GitHub CLI for PRs, CI runs, repo secrets and settings; git itself keeps using SSH
    programs.gh = {
      enable = true;
      package = ghWithToken;
      gitCredentialHelper.enable = false;
      settings.git_protocol = "ssh";
    };
  };

  #: GitHub token for the gh CLI
  sops.secrets.gh_token = {
    sopsFile = ./github.yaml;
    key = "gh_token";
    path = ghTokenFile;
    owner = "lab";
    group = "lab";
    mode = "0400";
  };

  #: configure and enable doppler
  sops.secrets.doppler_token = {
    sopsFile = ./doppler.yaml;
    key = dopplerTokenKey;
    path = "/var/lib/homelab-secrets/doppler/doppler_token";
    owner = "lab";
    group = "lab";
    mode = "0600";
  };

  services.homelab.doppler = {
    enable = true;

    user = "lab";
    scopeDir = "/home/lab";

    tokenFile = "/var/lib/homelab-secrets/doppler/doppler_token";

    project = dopplerProject;
    dopplerConfig = dopplerConfig;
  };
}
