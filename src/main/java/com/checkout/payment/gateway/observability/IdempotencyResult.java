package com.checkout.payment.gateway.observability;

/** Bounded metric labels for requests served or rejected using an existing key. */
public enum IdempotencyResult {
  COMPLETED("Hit", "Completed"),
  UNKNOWN("Hit", "Unknown"),
  IN_PROGRESS("Conflict", "InProgress"),
  PAYLOAD_MISMATCH("Conflict", "PayloadMismatch");

  private final String result;
  private final String reason;

  IdempotencyResult(String result, String reason) {
    this.result = result;
    this.reason = reason;
  }

  String result() {
    return result;
  }

  String reason() {
    return reason;
  }
}
