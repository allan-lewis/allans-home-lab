package com.allanshomelab.watchman.openapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps {@code apps/watchman/openapi.json}, the operator↔watchman contract, identical to what the
 * code serves. If it's stale, this fails; {@code just openapi} rewrites it. operator's CI checks
 * its own models against the same file.
 */
@SpringBootTest(
    properties = {
      "PROMETHEUS_URL=http://prometheus.invalid",
      "WATCHMAN_AUTH_ISSUER_URI=https://issuer.invalid/",
      "WATCHMAN_AUTH_AUDIENCES=operator-client",
      "watchman.polling.enabled=false"
    })
@AutoConfigureMockMvc
class OpenApiContractTests {

  private static final JsonMapper JSON =
      JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
          .build();

  @Autowired private MockMvc mvc;

  @Test
  void openapiJsonMatchesTheCode() throws Exception {
    var served =
        mvc.perform(get("/api/public/openapi.json"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    // Re-serialized so the file's formatting is stable, whatever springdoc's writer does.
    var generated = JSON.writeValueAsString(JSON.readTree(served)) + "\n";

    var file = Path.of(System.getProperty("watchman.openapi.file", "openapi.json"));
    if (Boolean.getBoolean("watchman.openapi.update")) {
      Files.writeString(file, generated);
      return;
    }

    assertThat(read(file))
        .as("openapi.json is out of date with the code; run `just watchman openapi` and commit it")
        .isEqualTo(generated);
  }

  private static String read(Path file) throws IOException {
    return Files.exists(file) ? Files.readString(file) : "";
  }
}
