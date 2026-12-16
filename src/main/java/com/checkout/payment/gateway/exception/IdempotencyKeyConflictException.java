package com.checkout.payment.gateway.exception;

public class IdempotencyKeyConflictException extends RuntimeException{

  private IdempotencyKeyConflictException(String message) {
    super(message);
  }

  public static IdempotencyKeyConflictException payloadMismatch() {
    return new IdempotencyKeyConflictException(
        "Idempotency key has already been used with a different request");
  }

  public static IdempotencyKeyConflictException inProgress() {
    return new IdempotencyKeyConflictException(
        "A request with this idempotency key is still being processed");
  }
}
