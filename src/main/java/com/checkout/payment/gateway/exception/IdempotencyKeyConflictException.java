package com.checkout.payment.gateway.exception;

/**
 * Represents a conflict when a payment request reuses an idempotency key.
 * {@link CommonExceptionHandler} maps this exception to HTTP 409 (Conflict).
 */
public class IdempotencyKeyConflictException extends RuntimeException {

  /**
   * @param message a merchant-facing description of the conflict
   */
  private IdempotencyKeyConflictException(String message) {
    super(message);
  }

  /**
   * Creates a conflict for a key previously used with different payment details.
   *
   * @return an exception describing the payload mismatch
   */
  public static IdempotencyKeyConflictException payloadMismatch() {
    return new IdempotencyKeyConflictException(
        "Idempotency key has already been used with a different request");
  }

  /**
   * Creates a conflict for a key whose original request is still being processed.
   *
   * @return an exception describing the pending request
   */
  public static IdempotencyKeyConflictException inProgress() {
    return new IdempotencyKeyConflictException(
        "A request with this idempotency key is still being processed");
  }
}
