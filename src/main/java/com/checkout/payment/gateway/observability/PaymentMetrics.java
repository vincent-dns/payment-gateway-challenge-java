package com.checkout.payment.gateway.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.util.EnumMap;
import java.util.Map;

/**
 * Counts payment attempts by {@link PaymentOutcome} and repository lookups
 * by {@link RetrievalResult}. Idempotency hits and conflicts count separately.
 */
@Component
public class PaymentMetrics {

  static final String PAYMENTS_PROCESSED = "payments.processed";

  static final String PAYMENTS_RETRIEVED = "payments.retrieved";

  static final String PAYMENTS_IDEMPOTENCY = "payments.idempotency";

  static final String OUTCOME_TAG = "outcome";

  static final String RESULT_TAG = "result";

  private final Map<PaymentOutcome, Counter> processedCounters =
      new EnumMap<>(PaymentOutcome.class);

  private final Map<RetrievalResult, Counter> retrievedCounters =
      new EnumMap<>(RetrievalResult.class);

  private final Map<IdempotencyResult, Counter> idempotencyCounters =
      new EnumMap<>(IdempotencyResult.class);

  /**
   * Registers every supported tag value so that counters are visible even
   * before the first occurrence of an outcome or result.
   *
   * @param registry the Micrometer registry that publishes the counters
   */
  public PaymentMetrics(MeterRegistry registry) {
    for (PaymentOutcome outcome : PaymentOutcome.values()) {
      processedCounters.put(outcome, Counter.builder(PAYMENTS_PROCESSED)
          .description("Number of payment requests by outcome")
          .tag(OUTCOME_TAG, outcome.tagValue())
          .register(registry));
    }
    for (RetrievalResult result : RetrievalResult.values()) {
      retrievedCounters.put(result, Counter.builder(PAYMENTS_RETRIEVED)
          .description("Number of payment retrievals by result")
          .tag(RESULT_TAG, result.tagValue())
          .register(registry));
    }
    for (IdempotencyResult result : IdempotencyResult.values()) {
      idempotencyCounters.put(result, Counter.builder(PAYMENTS_IDEMPOTENCY)
          .description("Payment idempotency hits and conflicts by reason")
          .tag(RESULT_TAG, result.result())
          .tag("reason", result.reason())
          .register(registry));
    }
  }

  /** Counts one replay or conflict without counting a new authorization or lookup. */
  public void record(IdempotencyResult result) {
    idempotencyCounters.get(result).increment();
  }

  /**
   * Increments {@code payments.processed} once for the supplied outcome.
   *
   * @param outcome the outcome of a single payment attempt
   */
  public void record(PaymentOutcome outcome) {
    processedCounters.get(outcome).increment();
  }

  /**
   * Increments {@code payments.retrieved} once for the supplied result.
   *
   * @param result whether the repository contained the requested payment
   */
  public void record(RetrievalResult result) {
    retrievedCounters.get(result).increment();
  }
}
