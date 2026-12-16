package com.checkout.payment.gateway.client;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BankAuthorizationResult {

  boolean authorized;

  String authorizationCode;

  public static BankAuthorizationResult approved(String authorizationCode) {
    return new BankAuthorizationResult(true, authorizationCode);
  }

  public static BankAuthorizationResult declined() {
    return new BankAuthorizationResult(false, null);
  }
}
