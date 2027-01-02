package com.allanshomelab.watchman.prometheus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class PrometheusClientTests {

  private MockRestServiceServer server;
  private PrometheusClient client;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder().baseUrl("http://prometheus.test");
    server = MockRestServiceServer.bindTo(builder).build();
    client = new PrometheusClient(builder.build(), Duration.ofMinutes(1));
  }

  @Test
  void sendsTheQueryEncodedAndParsesEachSeries() {
    server
        .expect(method(HttpMethod.GET))
        .andExpect(
            requestTo(org.hamcrest.Matchers.startsWith("http://prometheus.test/api/v1/query?")))
        .andExpect(queryParam("query", "up%7Bjob%3D%22gatus%22%7D"))
        .andRespond(
            withSuccess(
                """
                {"status":"success","data":{"resultType":"vector","result":[
                  {"metric":{"key":"a","job":"gatus"},"value":[1766880000.123,"1"]},
                  {"metric":{"key":"b"},"value":[1766880000.123,"0.9993"]}
                ]}}
                """,
                MediaType.APPLICATION_JSON));

    var samples = client.query("up{job=\"gatus\"}");

    assertThat(samples)
        .containsExactly(
            new PrometheusClient.Sample(Map.of("key", "a", "job", "gatus"), "1", 1766880000.123),
            new PrometheusClient.Sample(Map.of("key", "b"), "0.9993", 1766880000.123));
    server.verify();
  }

  @Test
  void rangeQuerySendsTheWindowAndParsesPoints() {
    server
        .expect(method(HttpMethod.GET))
        .andExpect(
            requestTo(
                org.hamcrest.Matchers.startsWith("http://prometheus.test/api/v1/query_range?")))
        .andExpect(queryParam("query", "up"))
        .andExpect(queryParam("start", "1766448000"))
        .andExpect(queryParam("end", "1766534400"))
        .andExpect(queryParam("step", "86400"))
        .andRespond(
            withSuccess(
                """
                {"status":"success","data":{"resultType":"matrix","result":[
                  {"metric":{"key":"a"},"values":[[1766448000.5,"1"],[1766534400,"NaN"]]}
                ]}}
                """,
                MediaType.APPLICATION_JSON));

    var series =
        client.queryRange(
            "up",
            Instant.ofEpochSecond(1766448000),
            Instant.ofEpochSecond(1766534400),
            Duration.ofDays(1));

    assertThat(series)
        .containsExactly(
            new PrometheusClient.RangeSeries(
                Map.of("key", "a"),
                List.of(
                    new PrometheusClient.Point(Instant.ofEpochSecond(1766448000), "1"),
                    new PrometheusClient.Point(Instant.ofEpochSecond(1766534400), "NaN"))));
    server.verify();
  }

  @Test
  void anErrorStatusIsAPrometheusException() {
    server.expect(method(HttpMethod.GET)).andRespond(withServerError());

    assertThatThrownBy(() -> client.query("up")).isInstanceOf(PrometheusException.class);
  }

  @Test
  void anUnsuccessfulBodyIsAPrometheusException() {
    server
        .expect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                """
                {"status":"error","errorType":"bad_data","error":"parse error"}
                """,
                MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.query("up{")).isInstanceOf(PrometheusException.class);
  }

  @Test
  void instantQueriesSendTheLookback() {
    server
        .expect(method(HttpMethod.GET))
        .andExpect(queryParam("lookback_delta", "60s"))
        .andRespond(
            withSuccess(
                """
                {"status":"success","data":{"resultType":"vector","result":[]}}
                """,
                MediaType.APPLICATION_JSON));

    assertThat(client.query("up")).isEmpty();
    server.verify();
  }
}
