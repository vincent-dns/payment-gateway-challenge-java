package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.model.PaymentRequest;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public final class BankPaymentRequest {

  @JsonProperty("card_number")
  private String cardNumber;

  @JsonProperty("expiry_date")
  private String expiryDate;

  private String currency;

  private long amount;

  private String cvv;

  public static BankPaymentRequest from(PaymentRequest r) {
    return new BankPaymentRequest();
  }

}
