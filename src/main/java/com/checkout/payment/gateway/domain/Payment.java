package com.checkout.payment.gateway.domain;

import com.checkout.payment.gateway.enums.PaymentStatus;
import lombok.Getter;
import lombok.Setter;
import java.util.UUID;

@Getter
@Setter
public final class Payment {

  private UUID id;

  private PaymentStatus status;

  private String merchantId;

  private String currency;

  private long amount;

  private int expiryMonth;

  private int expiryYear;

  private String cardNumberLastFour;

  private String merchantReference;

}
