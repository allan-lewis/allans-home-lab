{ rexFlake, ... }:

{
  #: start the lab user's rex server at boot and keep it running while logged out
  users.users.lab.linger = true;

  #: rex personal server, running as the lab user so sessions get its shell and dotfiles
  home-manager.users.lab = {
    imports = [ rexFlake.homeManagerModules.default ];

    programs.rex.enable = true;
    services.rex.enable = true;

    #: lets programs.rex add its ssh guard, so ssh out of a rex pane doesn't send TERM=xterm-rex to hosts that don't know it
    programs.ssh = {
      enable = true;
      enableDefaultConfig = false;
    };
  };
}
