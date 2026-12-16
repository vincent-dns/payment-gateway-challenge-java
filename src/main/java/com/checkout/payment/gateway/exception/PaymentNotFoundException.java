package com.checkout.payment.gateway.exception;

import java.util.UUID;

/**
 * Thrown when no stored payment matches the requested ID.
 * {@link CommonExceptionHandler} maps this exception to HTTP 404 (Not Found).
 */
public final class PaymentNotFoundException extends RuntimeException {

  /**
   * Creates an exception for an unsuccessful payment lookup.
   *
   * @param id the payment ID used in the lookup
   */
  public PaymentNotFoundException(UUID id) {
    super("Payment with id " + id + " was not found");
  }

}
