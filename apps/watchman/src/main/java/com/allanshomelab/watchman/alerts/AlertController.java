package com.allanshomelab.watchman.alerts;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AlertController {

  private final AlertService service;

  AlertController(AlertService service) {
    this.service = service;
  }

  /** Every firing alert, with its silences. */
  @GetMapping("/api/alerts")
  List<FiringAlert> alerts() {
    return service.current();
  }
}
