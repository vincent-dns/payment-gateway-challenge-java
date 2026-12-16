package com.checkout.payment.gateway.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.util.EnumMap;
import java.util.Map;

@Component
public class PaymentMetrics {

  private static final String PAYMENTS_PROCESSED = "payments.processed";

  private static final String OUTCOME_TAG = "outcome";

  private final Map<PaymentOutcome, Counter> counters = new EnumMap<>(PaymentOutcome.class);

  public PaymentMetrics(MeterRegistry registry) {
    for (PaymentOutcome outcome : PaymentOutcome.values()) {
      counters.put(outcome, Counter.builder(PAYMENTS_PROCESSED)
          .description("Number of payment requests by outcome")
          .tag(OUTCOME_TAG, outcome.tagValue())
          .register(registry));
    }
  }

  public void record(PaymentOutcome outcome) {
    counters.get(outcome).increment();
  }
}
