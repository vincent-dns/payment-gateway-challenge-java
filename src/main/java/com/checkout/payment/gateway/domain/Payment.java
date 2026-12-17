package com.checkout.payment.gateway.domain;

import com.checkout.payment.gateway.enums.PaymentStatus;
import java.time.Instant;
import java.util.UUID;
import lombok.Builder;
import lombok.NonNull;
import lombok.ToString;
import lombok.Value;

/**
 * Immutable snapshot of a payment after the acquiring bank has approved or declined it.
 * Requests rejected during gateway validation do not create a payment record.
 *
 * <p>Only the last four digits of the card number may be retained. Never store
 * the full card number or CVV in this record, including in merchant references.
 */
@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
public class Payment {

  /** Gateway-generated identifier used to retrieve this payment. */
  @NonNull
  @ToString.Include
  UUID id;

  /** Bank decision, either {@link PaymentStatus#AUTHORIZED} or {@link PaymentStatus#DECLINED}. */
  @NonNull
  @ToString.Include
  PaymentStatus status;

  /** Merchant identifier resolved by the gateway at payment creation. */
  @NonNull
  String merchantId;

  /** ISO 4217 currency code for the requested amount. */
  @NonNull
  String currency;

  /** Amount requested in minor currency units, even if the bank declined the payment. */
  long amount;

  /** Card expiry month at submission, from 1 (January) to 12 (December). */
  int expiryMonth;

  /** Four-digit card expiry year at submission. */
  int expiryYear;

  /** Four-digit card suffix stored as text to preserve leading zeros. */
  @NonNull
  String cardNumberLastFour;

  /** Optional reference supplied by the merchant for reconciliation. */
  String merchantReference;

  /** Time the gateway created this record after receiving the bank decision. */
  @NonNull
  Instant createdAt;

  /** Keeps merchant data out of the builder's diagnostic output. */
  public static class PaymentBuilder {
    @Override
    public String toString() {
      return "PaymentBuilder[redacted]";
    }
  }
}
