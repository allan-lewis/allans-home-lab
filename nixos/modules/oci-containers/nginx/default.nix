{
  services.homelab.containers.nginx = {
    image = "docker.io/library/nginx:1.31.11@sha256:54404a4fa906bf6875627a8517696cb2d0da2292b805a16969914e577d395469";
    port = 80;
  };
}
