package com.allanshomelab.watchman.tasks;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TaskController {

  private final TaskService service;

  TaskController(TaskService service) {
    this.service = service;
  }

  /** Every scheduled task's age against its allowance, by host then name. */
  @GetMapping("/api/tasks")
  List<HomelabTask> tasks() {
    return service.current();
  }
}
