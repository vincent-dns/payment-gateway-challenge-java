package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Value;
import java.util.UUID;

@Value
@Builder
public class PaymentResponse {

  UUID id;

  PaymentStatus status;

  @JsonProperty("card_number_last_four")
  String cardNumberLastFour;

  @JsonProperty("expiry_month")
  int expiryMonth;

  @JsonProperty("expiry_year")
  int expiryYear;

  String currency;

  long amount;

  @JsonInclude(JsonInclude.Include.NON_NULL)
  String reference;

  public static PaymentResponse from(Payment payment) {
    return PaymentResponse.builder()
        .id(payment.getId())
        .status(payment.getStatus())
        .cardNumberLastFour(payment.getCardNumberLastFour())
        .expiryMonth(payment.getExpiryMonth())
        .expiryYear(payment.getExpiryYear())
        .currency(payment.getCurrency())
        .amount(payment.getAmount())
        .reference(payment.getMerchantReference())
        .build();
  }
}
