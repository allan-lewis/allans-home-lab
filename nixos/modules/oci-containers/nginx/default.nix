{
  services.homelab.containers.nginx = {
    image = "docker.io/library/nginx:1.31.11@sha256:144b24fd704def7924df78fac0fc838b95c576bdf332d36884b285eca2a010ad";
    port = 80;
  };
}
