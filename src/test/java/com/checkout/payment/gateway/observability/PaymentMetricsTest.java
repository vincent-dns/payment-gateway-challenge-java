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
  void countsHitsAndConflictsIndependentlyFromAuthorizationsAndLookups() {
    var counters = registry.find("payments.idempotency").counters();
    assertThat(counters).hasSize(4).allMatch(counter -> counter.count() == 0);
    metrics.record(IdempotencyResult.COMPLETED);
    metrics.record(IdempotencyResult.COMPLETED);
    metrics.record(IdempotencyResult.UNKNOWN);
    metrics.record(IdempotencyResult.IN_PROGRESS);
    metrics.record(IdempotencyResult.PAYLOAD_MISMATCH);

    assertThat(idempotencyCount("Hit", "Completed")).isEqualTo(2);
    assertThat(idempotencyCount("Hit", "Unknown")).isEqualTo(1);
    assertThat(idempotencyCount("Conflict", "InProgress")).isEqualTo(1);
    assertThat(idempotencyCount("Conflict", "PayloadMismatch")).isEqualTo(1);
    assertThat(registry.get("payments.processed").counters()).allMatch(c -> c.count() == 0);
    assertThat(registry.get("payments.retrieved").counters()).allMatch(c -> c.count() == 0);
  }

  private double idempotencyCount(String result, String reason) {
    return registry.get("payments.idempotency").tags("result", result, "reason", reason)
        .counter().count();
  }

  @Test
  void usesAgreedMetricAndTagNames() {
    assertThat(registry.find("payments.processed").tag("outcome", "Authorized").counter())
        .isNotNull();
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
