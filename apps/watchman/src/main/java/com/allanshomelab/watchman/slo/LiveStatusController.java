package com.allanshomelab.watchman.slo;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LiveStatusController {

  private final LiveStatusService service;

  LiveStatusController(LiveStatusService service) {
    this.service = service;
  }

  /** The live state of every public check, for the status page. Needs no token. */
  @GetMapping("/api/public/live-status")
  List<LiveCheckStatus> liveStatus() {
    return service.current();
  }
}
