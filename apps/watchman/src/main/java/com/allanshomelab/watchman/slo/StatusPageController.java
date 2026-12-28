package com.allanshomelab.watchman.slo;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The public status page's data. Needs no token. */
@RestController
class StatusPageController {

  private final LiveStatusService liveStatus;
  private final SloStatusService sloStatus;

  StatusPageController(LiveStatusService liveStatus, SloStatusService sloStatus) {
    this.liveStatus = liveStatus;
    this.sloStatus = sloStatus;
  }

  /** The live state of every public check. */
  @GetMapping("/api/public/live-status")
  List<LiveCheckStatus> liveStatus() {
    return liveStatus.current();
  }

  /** The 28-day SLO and daily grid of every public check. */
  @GetMapping("/api/public/slo-status")
  List<SloCheckStatus> sloStatus() {
    return sloStatus.current();
  }
}
