package com.allanshomelab.watchman.prometheus;

import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Runs instant PromQL queries against Prometheus's HTTP API. */
public class PrometheusClient {

  private final RestClient restClient;

  public PrometheusClient(RestClient restClient) {
    this.restClient = restClient;
  }

  /**
   * Runs an instant query and returns one sample per series.
   *
   * @throws PrometheusException if Prometheus can't be reached, or answers with an error
   */
  public List<Sample> query(String promql) {
    QueryResponse response;
    try {
      response =
          restClient
              .get()
              // A URI template variable, so PromQL's braces and quotes get encoded rather than
              // read as template syntax.
              .uri(
                  builder -> builder.path("/api/v1/query").queryParam("query", "{q}").build(promql))
              .retrieve()
              .body(QueryResponse.class);
    } catch (RestClientException e) {
      throw new PrometheusException("query failed: " + promql, e);
    }

    if (response == null || !"success".equals(response.status()) || response.data() == null) {
      throw new PrometheusException("unsuccessful response for: " + promql, null);
    }

    return response.data().result().stream()
        .map(result -> new Sample(result.metric(), result.value().get(1).toString()))
        .toList();
  }

  /**
   * One series from an instant query.
   *
   * @param labels the series' labels
   * @param value the sample value as Prometheus sent it, e.g. {@code "1"} or {@code "0.9993"}
   */
  public record Sample(Map<String, String> labels, String value) {}

  record QueryResponse(String status, Data data) {}

  record Data(List<Result> result) {}

  /** {@code value} is {@code [<unix time>, "<value>"]}. */
  record Result(Map<String, String> metric, List<Object> value) {}
}
