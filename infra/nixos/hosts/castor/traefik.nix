{ authentikHost, hostDns, hostIp4Address, hostIp4Gateway, hostInterface, hostName, nixosVersion, ... }:

{
  imports = [
    ../../profiles/traefik
  ];

  homelab.traefik = {
    authentikIpAddress = authentikHost;

    services = [
      {
        name = "alertmanager";
        host = "alertmanager.nixos.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:3070";
        authentik = false;
      }
      {
        name = "allans-home-lab";
        host = "allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:8976";
        authentik = false;
      }
      {
        name = "authentik";
        host = "authn.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:9180";
        authentik = false;
      }
      {
        name = "bazarr";
        host = "bazarr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:6767";
        authentik = false;
      }
      {
        name = "frigate";
        host = "nvr.allanshomelab.com";
        url = "http://capella.ip.allanshomelab.com:8971";
        authentik = false;
      }
      {
        name = "gateway";
        host = "gateway.unifi.allanshomelab.com";
        url = "https://192.168.10.1";
        authentik = false;
      }
      {
        name = "gatus";
        host = "gatus.nixos.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:8080";
        authentik = false;
      }
      {
        name = "canopus";
        host = "canopus.hosts.allanshomelab.com";
        url = "http://canopus.ip.allanshomelab.com:8000";
        authentik = false;
      }
      {
        name = "rigel";
        host = "rigel.hosts.allanshomelab.com";
        url = "http://rigel.ts.allanshomelab.com";
        authentik = false;
      }
      {
        name = "polaris";
        host = "polaris.hosts.allanshomelab.com";
        url = "http://polaris.ip.allanshomelab.com";
        authentik = false;
      }
      {
        name = "grafana";
        host = "grafana.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:3071";
        authentik = false;
      }
      {
        name = "homepage";
        host = "homepage.nixos.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:3007";
        authentik = false;
      }
      {
        name = "immich";
        host = "photos.allanandvaia.com";
        url = "http://antares.ip.allanshomelab.com:2283";
        authentik = false;
      }
      {
        name = "it-tools";
        host = "tools.nixos.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:8386";
        authentik = false;
      }
      {
        name = "jellyfin";
        host = "jellyfin.media.allanshomelab.com";
        url = "http://antares.ip.allanshomelab.com:8096";
        authentik = false;
      }
      {
        name = "lidarr";
        host = "lidarr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:8686";
        authentik = false;
      }
      {
        name = "nginx";
        host = "nginx.nixos.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com";
        authentik = false;
      }
      {
        name = "no-geeks-brewing";
        host = "nogeeksbrewing.com";
        url = "http://pollux.ip.allanshomelab.com";
        authentik = true;
      }
      {
        name = "pennywise";
        host = "pennywise.hosts.allanshomelab.com";
        url = "https://pennywise.ip.allanshomelab.com";
        authentik = false;
      }
      {
        name = "plex";
        host = "plex.media.allanshomelab.com";
        url = "http://antares.ip.allanshomelab.com:32400";
        authentik = false;
      }
      {
        name = "prometheus";
        host = "prometheus.nixos.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:3072";
        authentik = false;
      }
      {
        name = "prowlarr";
        host = "prowlarr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:9696";
        authentik = false;
      }
      {
        name = "radarr";
        host = "radarr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:7878";
        authentik = false;
      }
      {
        name = "sirius";
        host = "sirius.hosts.allanshomelab.com";
        url = "https://sirius.ip.allanshomelab.com:8006";
        authentik = false;
      }
      {
        name = "sirius-kvm";
        host = "sirius.kvm.allanshomelab.com";
        url = "http://sirius-kvm.hosts.allanshomelab.com";
        authentik = false;
      }
      {
        name = "seerr";
        host = "seerr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:5055";
        authentik = false;
      }
      {
        name = "sonarr";
        host = "sonarr.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:8989";
        authentik = false;
      }
      {
        name = "tautulli";
        host = "tautulli.media.allanshomelab.com";
        url = "http://antares.ip.allanshomelab.com:8181";
        authentik = false;
      }
      {
        name = "traefik";
        host = "traefik.nixos.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:8088";
        authentik = false;
      }
      {
        name = "transmission";
        host = "transmission.media.allanshomelab.com";
        url = "http://regulus.ip.allanshomelab.com:9091";
        authentik = false;
      }
      {
        name = "trilium";
        host = "notes.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:8376";
        authentik = false;
      }
      {
        name = "vault0";
        host = "129monroe.com";
        url = "http://castor.ip.allanshomelab.com:35550";
        authentik = false;
        excludeAdmin = true;
      }
      {
        name = "vault1";
        host = "vault.129monroe.com";
        url = "http://castor.ip.allanshomelab.com:35550";
        authentik = false;
        excludeAdmin = true;
      }
      {
        name = "vault2";
        host = "vault.allanshomelab.com";
        url = "http://castor.ip.allanshomelab.com:35550";
        authentik = false;
        excludeAdmin = true;
      }
      {
        name = "watchman";
        host = "watchman.nixos.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:9204";
        # watchman checks Authentik tokens itself; operator calls it with them.
        authentik = false;
      }
      {
        name = "whoami";
        host = "whoami.nixos.allanshomelab.com";
        url = "http://localhost:8180";
        authentik = false;
      }
      {
        name = "home-assistant-0";
        host = "home.allanandvaia.com";
        url = "http://100.67.41.102:8123";
        authentik = false;
      }
      {
        name = "home-assistant-1";
        host = "allanandvaia.com";
        url = "http://100.67.41.102:8123";
        authentik = false;
      }
      {
        name = "home-assistant-2";
        host = "home.allanshomelab.com";
        url = "http://procyon.ip.allanshomelab.com";
        authentik = false;
      }
      {
        name = "homelab-dev";
        host = "homelab-dev.nixos.allanshomelab.com";
        url = "http://bellatrix.ip.allanshomelab.com:3000";
      }
      {
        name = "checkmk";
        host = "checkmk.allanshomelab.com";
        url = "http://pollux.ip.allanshomelab.com:8080";
      }
    ];
  };
}
