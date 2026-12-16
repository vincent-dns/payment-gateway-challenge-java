package com.checkout.payment.gateway.domain;

import com.checkout.payment.gateway.enums.PaymentStatus;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents a payment after the acquiring bank has approved or declined it.
 * Requests rejected during gateway validation do not create a payment record.
 *
 * <p>Only the last four digits of the card number may be retained. Never store
 * the full card number or CVV in this record, including in merchant references.
 */
@Getter
@Setter
@Builder
public final class Payment {

  /** Gateway-generated identifier used to retrieve this payment. */
  @NonNull
  private UUID id;

  /** Bank decision, either {@link PaymentStatus#AUTHORIZED} or {@link PaymentStatus#DECLINED}. */
  @NonNull
  private PaymentStatus status;

  /** Merchant identifier, currently unset by the payment service. */
  private String merchantId;

  /** ISO 4217 currency code for the requested amount. */
  @NonNull
  private String currency;

  /** Amount requested in minor currency units, even if the bank declined the payment. */
  private long amount;

  /** Card expiry month at submission, from 1 (January) to 12 (December). */
  private int expiryMonth;

  /** Four-digit card expiry year at submission. */
  private int expiryYear;

  /** Four-digit card suffix stored as text to preserve leading zeros. */
  @NonNull
  private String cardNumberLastFour;

  /** Optional reference supplied by the merchant for reconciliation. */
  private String merchantReference;

  /** Time the gateway created this record after receiving the bank decision. */
  @NonNull
  private Instant createdAt;

}
