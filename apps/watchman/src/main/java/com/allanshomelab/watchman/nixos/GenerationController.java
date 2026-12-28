package com.allanshomelab.watchman.nixos;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GenerationController {

  private final GenerationService service;

  GenerationController(GenerationService service) {
    this.service = service;
  }

  /** Every NixOS host's current and booted generation, by host. */
  @GetMapping("/api/generations")
  List<NixosGeneration> generations() {
    return service.current();
  }
}
