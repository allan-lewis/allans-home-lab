package com.allanshomelab.watchman.prometheus;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Runs instant PromQL queries against Prometheus's HTTP API. */
public class PrometheusClient {

  private final RestClient restClient;
  private final String lookbackDelta;

  /**
   * @param lookbackDelta sent with every instant query as {@code lookback_delta} (see {@link
   *     PrometheusProperties#lookbackDelta()})
   */
  public PrometheusClient(RestClient restClient, Duration lookbackDelta) {
    this.restClient = restClient;
    this.lookbackDelta = lookbackDelta.toSeconds() + "s";
  }

  /**
   * Runs an instant query and returns one sample per series. Series whose latest sample is older
   * than the lookback are left out.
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
              .uri(builder ->
                  builder
                      .path("/api/v1/query")
                      .queryParam("query", "{q}")
                      .queryParam("lookback_delta", lookbackDelta)
                      .build(promql))
              .retrieve()
              .body(QueryResponse.class);
    } catch (RestClientException e) {
      throw new PrometheusException("query failed: " + promql, e);
    }

    if (response == null || !"success".equals(response.status()) || response.data() == null) {
      throw new PrometheusException("unsuccessful response for: " + promql, null);
    }

    return response.data().result().stream()
        .map(result ->
            new Sample(
                result.metric(),
                result.value().get(1).toString(),
                ((Number) result.value().get(0)).doubleValue()))
        .toList();
  }

  /**
   * Runs a range query and returns one series per label set, each with its points in time order.
   *
   * @throws PrometheusException if Prometheus can't be reached, or answers with an error
   */
  public List<RangeSeries> queryRange(String promql, Instant start, Instant end, Duration step) {
    RangeResponse response;
    try {
      response =
          restClient
              .get()
              .uri(builder ->
                  builder
                      .path("/api/v1/query_range")
                      .queryParam("query", "{q}")
                      .queryParam("start", start.getEpochSecond())
                      .queryParam("end", end.getEpochSecond())
                      .queryParam("step", step.toSeconds())
                      .build(promql))
              .retrieve()
              .body(RangeResponse.class);
    } catch (RestClientException e) {
      throw new PrometheusException("range query failed: " + promql, e);
    }

    if (response == null || !"success".equals(response.status()) || response.data() == null) {
      throw new PrometheusException("unsuccessful range response for: " + promql, null);
    }

    return response.data().result().stream()
        .map(result ->
            new RangeSeries(
                result.metric(),
                result.values().stream()
                    .map(point ->
                        new Point(
                            Instant.ofEpochSecond(((Number) point.get(0)).longValue()),
                            point.get(1).toString()))
                    .toList()))
        .toList();
  }

  /**
   * One series from an instant query.
   *
   * @param labels the series' labels
   * @param value the sample value as Prometheus sent it, e.g. {@code "1"} or {@code "0.9993"}
   * @param timestamp when it was evaluated, in Unix seconds with a fractional part
   */
  public record Sample(Map<String, String> labels, String value, double timestamp) {

    /** A sample whose evaluation time doesn't matter (mostly tests). */
    public Sample(Map<String, String> labels, String value) {
      this(labels, value, 0);
    }

    /** A label's value, or {@code ""} if the series doesn't have it. */
    public String label(String name) {
      return labels.getOrDefault(name, "");
    }

    /**
     * The value as a number: {@code 0} if it doesn't parse, {@code null} if it's {@code NaN} or
     * infinite (JSON has no such numbers).
     */
    public Double number() {
      double parsed;
      try {
        parsed = Double.parseDouble(value);
      } catch (NumberFormatException e) {
        return 0.0;
      }
      return Double.isFinite(parsed) ? parsed : null;
    }
  }

  /**
   * One series from a range query.
   *
   * @param labels the series' labels
   * @param points its samples, oldest first
   */
  public record RangeSeries(Map<String, String> labels, List<Point> points) {}

  /**
   * One sample of a range series.
   *
   * @param time when, truncated to the second
   * @param value the sample value as Prometheus sent it
   */
  public record Point(Instant time, String value) {}

  record QueryResponse(String status, Data data) {}

  record RangeResponse(String status, RangeData data) {}

  record RangeData(List<RangeResult> result) {}

  /** Each of {@code values} is {@code [<unix time>, "<value>"]}. */
  record RangeResult(Map<String, String> metric, List<List<Object>> values) {}

  record Data(List<Result> result) {}

  /** {@code value} is {@code [<unix time>, "<value>"]}. */
  record Result(Map<String, String> metric, List<Object> value) {}
}
