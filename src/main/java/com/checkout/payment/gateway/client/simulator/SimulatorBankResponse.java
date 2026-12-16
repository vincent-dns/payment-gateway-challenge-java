package com.checkout.payment.gateway.client.simulator;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public final class SimulatorBankResponse {

  private Boolean authorized;

  @JsonProperty("authorization_code")
  private String authorizationCode;

}
