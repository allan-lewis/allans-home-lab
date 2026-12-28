package com.allanshomelab.watchman.certificates;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CertificateController {

  private final CertificateService service;

  CertificateController(CertificateService service) {
    this.service = service;
  }

  /** Certificate expiry per Gatus-checked endpoint, soonest first. */
  @GetMapping("/api/certificates")
  List<CertificateExpiry> certificates() {
    return service.current();
  }
}
