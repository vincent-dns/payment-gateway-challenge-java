package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.exception.AcquiringBankException;

/**
 * Provides a common interface for card authorization across acquiring banks.
 */
public interface AcquiringBankClient {

  /**
   * Submits a card payment to the acquiring bank for authorization.
   *
   * <p>A decline is a normal result. If the request times out, the bank may
   * already have authorized the payment. Retrying could duplicate the authorization.
   *
   * @param payment the card details and amount to submit for authorization
   * @return the bank's approval or decline
   * @throws AcquiringBankException if communication fails or the bank returns
   *     an invalid response
   */
  BankAuthorizationResult authorize(BankAuthorizationRequest payment);

}
