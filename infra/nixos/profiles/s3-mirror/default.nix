{ remoteBackupRoot, ... }:

{
  homelab.managedDirectories.entries = {
    s3_mirror = {
      local = "/var/lib/s3-mirror";
      remote = "${remoteBackupRoot}/s3-mirror";
      restore = true;
      backup = true;
      owner = "root";
      group = "root";
      mode = "0755";
    };
  };

  services.homelab.s3LocalMirror = {
    enable = true;

    schedule = "Sat *-*-* 07:00:00";

    syncFlags = "--delete --only-show-errors";

    buckets = [
      "allans-home-lab-haos" # procyon's Home Assistant backups
      "gitops-homelab-orchestrator-disks"
      "gitops-homelab-orchestrator-haos" # the Allan & Vaia Home Assistant; remove when it's decommissioned
      "gitops-homelab-orchestrator-tf"
    ];
  }; 
}