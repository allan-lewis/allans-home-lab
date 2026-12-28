package com.allanshomelab.watchman.hosts;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HostController {

  private final HostService hosts;
  private final ScrapeTargetService targets;

  HostController(HostService hosts, ScrapeTargetService targets) {
    this.hosts = hosts;
    this.targets = targets;
  }

  /** Every host Gatus pings, with its addresses, by hostname. */
  @GetMapping("/api/hosts")
  List<HostStatus> hosts() {
    return hosts.current();
  }

  /** Every Prometheus scrape target, by instance, job and target. */
  @GetMapping("/api/up")
  List<ScrapeTarget> up() {
    return targets.current();
  }
}
