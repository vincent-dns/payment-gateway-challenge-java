package com.checkout.payment.gateway.client;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;

/**
 * Represents an acquiring bank's decision on a card payment.
 * Approvals carry a non-blank authorization code. Declines carry no code.
 */
@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class BankAuthorizationResult {

  boolean authorized;

  String authorizationCode;

  /**
   * Creates an approval with the authorization code supplied by the bank.
   *
   * @param authorizationCode the bank's authorization code
   * @return an approved result preserving the supplied code
   * @throws IllegalArgumentException if the code is null, empty, or blank
   */
  public static BankAuthorizationResult approved(String authorizationCode) {
    if (authorizationCode == null || authorizationCode.isBlank()) {
      throw new IllegalArgumentException("An approved payment requires an authorization code");
    }
    return new BankAuthorizationResult(true, authorizationCode);
  }

  /**
   * Creates a result for an explicit decline by the bank.
   *
   * @return a declined result with a {@code null} authorization code
   */
  public static BankAuthorizationResult declined() {
    return new BankAuthorizationResult(false, null);
  }
}
