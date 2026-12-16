package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Value;
import java.util.UUID;

/**
 * Represents a processed payment for both creation and lookup responses.
 * The card suffix is a string to preserve leading zeros.
 */
@Value
@Builder
public class PaymentResponse {

  /** Gateway identifier used to retrieve the payment. */
  UUID id;

  /** Bank decision for the processed payment, either authorized or declined. */
  PaymentStatus status;

  /** Only the last four digits of the card number are exposed. */
  @JsonProperty("card_number_last_four")
  String cardNumberLastFour;

  /** Card expiry month as submitted by the merchant. */
  @JsonProperty("expiry_month")
  int expiryMonth;

  /** Four-digit card expiry year. */
  @JsonProperty("expiry_year")
  int expiryYear;

  /** ISO 4217 currency code for the requested amount. */
  String currency;

  /** Requested amount in minor currency units, including for declined payments. */
  long amount;

  /** Merchant reference, omitted from JSON when absent. */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  String reference;

  /**
   * Maps a stored payment to the fields shared by creation and lookup responses.
   *
   * @param payment the processed payment
   * @return the merchant-facing payment details
   */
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
