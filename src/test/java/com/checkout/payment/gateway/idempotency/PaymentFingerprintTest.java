package com.checkout.payment.gateway.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.model.PaymentRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class PaymentFingerprintTest {

  private final PaymentFingerprint fingerprints = new PaymentFingerprint();

  static PaymentRequest request() {
    PaymentRequest request = new PaymentRequest();
    request.setCardNumber("2222405343240001");
    request.setExpiryYear(2099);
    request.setExpiryMonth(12);
    request.setCurrency("GBP");
    request.setAmount(1050L);
    request.setCvv("012");
    return request;
  }

  @Test
  void ignoresJsonOrderAndCvvAndTreatsMissingReferenceAsNull() throws Exception {
    var mapper = new ObjectMapper();
    var first = mapper.readValue("""
        {"amount":1050,"currency":"GBP","expiry_year":2099,"expiry_month":12,
         "card_number":"2222405343240001","cvv":"012"}
        """, PaymentRequest.class);
    var second = mapper.readValue("""
        {"reference":null,"cvv":"999","card_number":"2222405343240001",
         "expiry_month":12,"expiry_year":2099,"currency":"GBP","amount":1050}
        """, PaymentRequest.class);

    var digest = fingerprints.compute(first);
    assertThat(fingerprints.compute(second)).isEqualTo(digest).hasSameHashCodeAs(digest);
    assertThat(digest.toString()).isEqualTo("PaymentFingerprint[redacted]");
    assertThat(new PaymentFingerprint().compute(first)).isNotEqualTo(digest);
  }

  @Test
  void distinguishesEveryBusinessFieldIncludingCardsWithTheSameSuffix() {
    var original = fingerprints.compute(request());
    var card = request();
    card.setCardNumber("1111405343240001");
    var year = request();
    year.setExpiryYear(2098);
    var month = request();
    month.setExpiryMonth(11);
    var currency = request();
    currency.setCurrency("USD");
    var amount = request();
    amount.setAmount(1051L);
    var empty = request();
    empty.setReference("");
    var lower = request();
    lower.setReference("order");
    var upper = request();
    upper.setReference("Order");

    assertThat(java.util.List.of(card, year, month, currency, amount, empty, lower, upper))
        .extracting(fingerprints::compute).doesNotContain(original).doesNotHaveDuplicates();
  }
}
