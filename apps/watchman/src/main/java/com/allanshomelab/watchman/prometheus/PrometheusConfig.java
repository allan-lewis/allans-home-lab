package com.allanshomelab.watchman.prometheus;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class PrometheusConfig {

  @Bean
  PrometheusClient prometheusClient(RestClient.Builder builder, PrometheusProperties properties) {
    var requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(properties.timeout());
    requestFactory.setReadTimeout(properties.timeout());

    var restClient =
        builder.baseUrl(properties.url().toString()).requestFactory(requestFactory).build();
    return new PrometheusClient(restClient, properties.lookbackDelta());
  }
}
