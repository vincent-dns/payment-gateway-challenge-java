package com.checkout.payment.gateway.domain;

import com.checkout.payment.gateway.enums.PaymentStatus;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
public final class Payment {

  @NonNull
  private UUID id;

  @NonNull
  private PaymentStatus status;

  private String merchantId;

  @NonNull
  private String currency;

  private long amount;

  private int expiryMonth;

  private int expiryYear;

  @NonNull
  private String cardNumberLastFour;

  private String merchantReference;

  @NonNull
  private Instant createdAt;

}
