package com.allanshomelab.watchman.alertmanager;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Reads alerts and silences from Alertmanager's v2 API. */
public class AlertmanagerClient {

  private final RestClient restClient;

  public AlertmanagerClient(RestClient restClient) {
    this.restClient = restClient;
  }

  /**
   * Every alert Alertmanager knows about, with the silences that cover it.
   *
   * @throws AlertmanagerException if Alertmanager can't be reached or answers with an error
   */
  public List<Alert> alerts() {
    return get("/api/v2/alerts", new ParameterizedTypeReference<List<AlertJson>>() {}).stream()
        .map(alert ->
            new Alert(
                alert.labels() == null ? Map.of() : alert.labels(),
                alert.status() == null || alert.status().silencedBy() == null
                    ? List.of()
                    : alert.status().silencedBy()))
        .toList();
  }

  /**
   * Every silence, in any state.
   *
   * @throws AlertmanagerException if Alertmanager can't be reached or answers with an error
   */
  public List<Silence> silences() {
    return get("/api/v2/silences", new ParameterizedTypeReference<List<SilenceJson>>() {}).stream()
        .map(silence -> {
          Instant endsAt;
          try {
            endsAt = Instant.parse(silence.endsAt());
          } catch (DateTimeParseException | NullPointerException e) {
            endsAt = null;
          }
          var state = silence.status() == null ? "" : silence.status().state();
          return new Silence(silence.id(), endsAt, state);
        })
        .toList();
  }

  private <T> List<T> get(String path, ParameterizedTypeReference<List<T>> type) {
    try {
      var body = restClient.get().uri(path).retrieve().body(type);
      return body == null ? List.of() : body;
    } catch (RestClientException e) {
      throw new AlertmanagerException("request failed: " + path, e);
    }
  }

  /**
   * An alert, as Alertmanager has it.
   *
   * @param labels its labels
   * @param silencedBy the IDs of the silences that cover it
   */
  public record Alert(Map<String, String> labels, List<String> silencedBy) {}

  /**
   * A silence.
   *
   * @param id its ID
   * @param endsAt when it ends, or {@code null} if Alertmanager's time isn't RFC 3339
   * @param state {@code active}, {@code pending} or {@code expired}
   */
  public record Silence(String id, Instant endsAt, String state) {}

  record AlertJson(Map<String, String> labels, AlertStatusJson status) {}

  record AlertStatusJson(@JsonProperty("silencedBy") List<String> silencedBy) {}

  record SilenceJson(String id, @JsonProperty("endsAt") String endsAt, SilenceStatusJson status) {}

  record SilenceStatusJson(String state) {}
}
