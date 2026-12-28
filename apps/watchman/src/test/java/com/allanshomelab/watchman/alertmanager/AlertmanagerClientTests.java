package com.allanshomelab.watchman.alertmanager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AlertmanagerClientTests {

  private MockRestServiceServer server;
  private AlertmanagerClient client;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder().baseUrl("http://alertmanager.test");
    server = MockRestServiceServer.bindTo(builder).build();
    client = new AlertmanagerClient(builder.build());
  }

  @Test
  void readsAlertsAndWhatSilencesThem() {
    server
        .expect(requestTo("http://alertmanager.test/api/v2/alerts"))
        .andRespond(
            withSuccess(
                """
                [{"labels":{"alertname":"HostDown","instance":"pollux"},
                  "status":{"state":"suppressed","silencedBy":["s1"],"inhibitedBy":[]},
                  "fingerprint":"abc","startsAt":"2026-12-28T10:00:00Z"},
                 {"labels":{"alertname":"Watchdog"},"status":{"state":"active","silencedBy":[]}}]
                """,
                MediaType.APPLICATION_JSON));

    assertThat(client.alerts())
        .containsExactly(
            new AlertmanagerClient.Alert(
                Map.of("alertname", "HostDown", "instance", "pollux"), List.of("s1")),
            new AlertmanagerClient.Alert(Map.of("alertname", "Watchdog"), List.of()));
  }

  @Test
  void readsSilencesWithTheirEndTimes() {
    server
        .expect(requestTo("http://alertmanager.test/api/v2/silences"))
        .andRespond(
            withSuccess(
                """
                [{"id":"s1","endsAt":"2026-12-28T12:00:00.000Z","status":{"state":"active"},
                  "createdBy":"me","comment":"maintenance","matchers":[]},
                 {"id":"s2","endsAt":"not a time","status":{"state":"expired"}}]
                """,
                MediaType.APPLICATION_JSON));

    assertThat(client.silences())
        .containsExactly(
            new AlertmanagerClient.Silence("s1", Instant.parse("2026-12-28T12:00:00Z"), "active"),
            new AlertmanagerClient.Silence("s2", null, "expired"));
  }

  @Test
  void anErrorIsAnAlertmanagerException() {
    server
        .expect(requestTo("http://alertmanager.test/api/v2/alerts"))
        .andRespond(withServerError());

    assertThatThrownBy(client::alerts).isInstanceOf(AlertmanagerException.class);
  }
}
