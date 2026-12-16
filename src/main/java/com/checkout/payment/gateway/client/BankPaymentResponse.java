package com.checkout.payment.gateway.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public final class BankPaymentResponse {

  private boolean authorized;

  @JsonProperty("authorization_code")
  private String authorizationCode;

}
