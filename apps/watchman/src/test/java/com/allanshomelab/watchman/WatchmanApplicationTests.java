package com.allanshomelab.watchman;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "PROMETHEUS_URL=http://prometheus.invalid",
      "WATCHMAN_AUTH_ISSUER_URI=https://issuer.invalid/",
      "WATCHMAN_AUTH_AUDIENCES=operator-client",
      "watchman.polling.enabled=false"
    })
@AutoConfigureMockMvc
class WatchmanApplicationTests {

  @Autowired private MockMvc mvc;

  @Test
  void healthIsUp() throws Exception {
    mvc.perform(get("/api/public/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  @Test
  void readinessAndLivenessProbesAreExposed() throws Exception {
    mvc.perform(get("/api/public/health/liveness")).andExpect(status().isOk());
    mvc.perform(get("/api/public/health/readiness")).andExpect(status().isOk());
  }

  @Test
  void infoReportsTheBuildVersion() throws Exception {
    mvc.perform(get("/api/public/info"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.build.name").value("watchman"))
        .andExpect(jsonPath("$.build.version").exists());
  }

  @Test
  void otherActuatorEndpointsStayHidden() throws Exception {
    mvc.perform(get("/api/public/env")).andExpect(status().isNotFound());
    mvc.perform(get("/api/public/beans")).andExpect(status().isNotFound());
  }

  @Test
  void healthAndInfoAreOnlyUnderApiPublic() throws Exception {
    // Outside /api/public, everything needs a token first, so these are 401 rather than 404.
    mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/health")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/info")).andExpect(status().isUnauthorized());
  }

  @Test
  void liveStatusIsPublicAndEmptyBeforeTheFirstRefresh() throws Exception {
    mvc.perform(get("/api/public/live-status"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }

  @Test
  void sloStatusIsPublicAndEmptyBeforeTheFirstRefresh() throws Exception {
    mvc.perform(get("/api/public/slo-status"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }

  @Test
  void unknownPublicPathsAre404() throws Exception {
    mvc.perform(get("/api/public/nope")).andExpect(status().isNotFound());
  }

  @Test
  void unknownPrivatePathsNeedATokenBeforeTheyAre404() throws Exception {
    mvc.perform(get("/nope")).andExpect(status().isUnauthorized());
  }
}
