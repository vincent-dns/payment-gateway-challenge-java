package com.checkout.payment.gateway.exception;

import java.util.UUID;

public final class PaymentNotFoundException extends RuntimeException{

  public PaymentNotFoundException(UUID id) {
    super("Payment with id " + id + " was not found");
  }

}
