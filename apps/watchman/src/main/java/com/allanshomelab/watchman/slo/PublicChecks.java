package com.allanshomelab.watchman.slo;

import com.allanshomelab.watchman.prometheus.PrometheusClient.Sample;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Helpers shared by the status page's live and SLO views. */
final class PublicChecks {

  /** The current result of every public check; its labels also carry the {@code slo_*} meta. */
  static final String QUERY = "gatus_results_endpoint_success{slo_public=\"true\"}";

  private PublicChecks() {}

  /**
   * Parses a Prometheus sample value. {@code NaN}, infinities and junk count as no data.
   *
   * @return the value, or {@code null}
   */
  static Double ratio(String value) {
    try {
      var parsed = Double.parseDouble(value);
      return Double.isFinite(parsed) ? parsed : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** Maps each sample's {@code key} label to its value; samples without a key are skipped. */
  static Map<String, Double> ratiosByKey(List<Sample> samples) {
    var ratios = new HashMap<String, Double>();
    for (var sample : samples) {
      var key = sample.labels().get("key");
      var ratio = ratio(sample.value());
      if (key != null && ratio != null) {
        ratios.put(key, ratio);
      }
    }
    return ratios;
  }

  /** A label's value, treating an empty one as unset. */
  static String label(Map<String, String> labels, String name) {
    var value = labels.get(name);
    return value == null || value.isEmpty() ? null : value;
  }
}
