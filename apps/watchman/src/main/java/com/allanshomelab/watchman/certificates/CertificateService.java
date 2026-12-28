package com.allanshomelab.watchman.certificates;

import com.allanshomelab.watchman.cache.CachedView;
import com.allanshomelab.watchman.prometheus.PrometheusClient;
import java.util.Comparator;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** TLS certificate expiry for every endpoint Gatus checks, soonest first. */
@Service
public final class CertificateService {

  static final String QUERY = "gatus_results_certificate_expiration_seconds";

  private final PrometheusClient prometheus;
  private final CachedView<CertificateExpiry> view = new CachedView<>("certificates", this::fetch);

  public CertificateService(PrometheusClient prometheus) {
    this.prometheus = prometheus;
  }

  public List<CertificateExpiry> current() {
    return view.current();
  }

  @Scheduled(fixedDelayString = "${watchman.certificates.refresh-interval:30s}")
  public void refresh() {
    view.refresh();
  }

  List<CertificateExpiry> fetch() {
    return prometheus.query(QUERY).stream()
        .map(sample ->
            new CertificateExpiry(
                sample.label("key"),
                sample.label("name"),
                sample.label("group"),
                sample.label("instance"),
                sample.label("target"),
                sample.number()))
        // Soonest first; a value that isn't a number sorts last.
        .sorted(
            Comparator.comparing(
                CertificateExpiry::certExpirySeconds,
                Comparator.nullsLast(Comparator.naturalOrder())))
        .toList();
  }
}
