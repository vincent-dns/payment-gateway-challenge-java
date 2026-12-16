package com.checkout.payment.gateway.model;

import lombok.Getter;
import lombok.Setter;
import java.util.UUID;

@Getter
@Setter
public final class Payment {

  private UUID id;

  private String merchantId;

  private String currency;

  private int amount;

}
