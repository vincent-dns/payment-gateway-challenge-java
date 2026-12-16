package com.checkout.payment.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

public class PaymentMetricsTest {

  private final MeterRegistry registry = new SimpleMeterRegistry();

  private final PaymentMetrics metrics = new PaymentMetrics(registry);

  @Test
  void registersAllProcessedOutcomesAtZeroOnStartup() {
    for (PaymentOutcome outcome : PaymentOutcome.values()) {
      assertThat(processedCount(outcome)).isZero();
    }
  }

  @Test
  void registersAllRetrievalResultsAtZeroOnStartup() {
    for (RetrievalResult result : RetrievalResult.values()) {
      assertThat(retrievedCount(result)).isZero();
    }
  }

  @Test
  void incrementsOnlyTheRecordedOutcome() {
    metrics.record(PaymentOutcome.DECLINED);
    metrics.record(PaymentOutcome.DECLINED);

    assertThat(processedCount(PaymentOutcome.DECLINED)).isEqualTo(2.0);
    assertThat(processedCount(PaymentOutcome.AUTHORIZED)).isZero();
    assertThat(processedCount(PaymentOutcome.REJECTED)).isZero();
    assertThat(processedCount(PaymentOutcome.BANK_ERROR)).isZero();
  }

  @Test
  void incrementsOnlyTheRecordedRetrievalResult() {
    metrics.record(RetrievalResult.NOT_FOUND);

    assertThat(retrievedCount(RetrievalResult.NOT_FOUND)).isEqualTo(1.0);
    assertThat(retrievedCount(RetrievalResult.FOUND)).isZero();
  }

  @Test
  void usesAgreedMetricAndTagNames() {
    assertThat(registry.find("payments.processed").tag("outcome", "Authorized").counter()).isNotNull();
    assertThat(registry.find("payments.retrieved").tag("result", "NotFound").counter()).isNotNull();
  }

  private double processedCount(PaymentOutcome outcome) {
    return registry.get(PaymentMetrics.PAYMENTS_PROCESSED)
        .tag(PaymentMetrics.OUTCOME_TAG, outcome.tagValue())
        .counter()
        .count();
  }

  private double retrievedCount(RetrievalResult result) {
    return registry.get(PaymentMetrics.PAYMENTS_RETRIEVED)
        .tag(PaymentMetrics.RESULT_TAG, result.tagValue())
        .counter()
        .count();
  }
}
