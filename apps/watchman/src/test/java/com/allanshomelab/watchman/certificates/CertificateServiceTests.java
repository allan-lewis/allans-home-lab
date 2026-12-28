package com.allanshomelab.watchman.certificates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allanshomelab.watchman.prometheus.PrometheusClient;
import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CertificateServiceTests {

  private static Sample cert(String key, String value) {
    return new Sample(
        Map.of(
            "key",
            key,
            "name",
            key.toUpperCase(java.util.Locale.ROOT),
            "group",
            "Sites",
            "instance",
            "castor",
            "target",
            "https://" + key + ".example.test"),
        value);
  }

  @Test
  void mapsEveryLabelAndSortsSoonestFirst() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(CertificateService.QUERY))
        .thenReturn(List.of(cert("late", "7776000"), cert("odd", "NaN"), cert("soon", "86400")));

    var certificates = new CertificateService(prometheus).fetch();

    assertThat(certificates)
        .containsExactly(
            new CertificateExpiry(
                "soon", "SOON", "Sites", "castor", "https://soon.example.test", 86400.0),
            new CertificateExpiry(
                "late", "LATE", "Sites", "castor", "https://late.example.test", 7776000.0),
            new CertificateExpiry(
                "odd", "ODD", "Sites", "castor", "https://odd.example.test", null));
  }

  @Test
  void missingLabelsAreEmpty() {
    var prometheus = mock(PrometheusClient.class);
    when(prometheus.query(CertificateService.QUERY)).thenReturn(List.of(new Sample(Map.of(), "1")));

    assertThat(new CertificateService(prometheus).fetch())
        .containsExactly(new CertificateExpiry("", "", "", "", "", 1.0));
  }
}
