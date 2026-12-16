package com.checkout.payment.gateway.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.util.EnumMap;
import java.util.Map;

@Component
public class PaymentMetrics {

  static final String PAYMENTS_PROCESSED = "payments.processed";

  static final String PAYMENTS_RETRIEVED = "payments.retrieved";

  static final String OUTCOME_TAG = "outcome";

  static final String RESULT_TAG = "result";

  private final Map<PaymentOutcome, Counter> processedCounters = new EnumMap<>(PaymentOutcome.class);

  private final Map<RetrievalResult, Counter> retrievedCounters = new EnumMap<>(RetrievalResult.class);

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
  }

  public void record(PaymentOutcome outcome) {
    processedCounters.get(outcome).increment();
  }

  public void record(RetrievalResult result) {
    retrievedCounters.get(result).increment();
  }
}
