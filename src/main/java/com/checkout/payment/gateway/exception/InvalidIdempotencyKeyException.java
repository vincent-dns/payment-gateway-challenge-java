package com.checkout.payment.gateway.exception;

/** Rejects a malformed key without including the supplied header in the error. */
public final class InvalidIdempotencyKeyException extends RuntimeException {

  public InvalidIdempotencyKeyException() {
    super("Idempotency-Key must be a UUID in 8-4-4-4-12 format");
  }
}
