package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonValue;

/** Machine-readable error codes serialized in {@link ErrorResponse}. */
public enum ErrorCode {

  /** The gateway could not process the HTTP request. */
  INVALID_REQUEST("invalid_request"),

  /** The supplied payment identifier is not a valid UUID. */
  INVALID_PAYMENT_ID("invalid_payment_id"),

  /** No stored payment matches the supplied identifier. */
  PAYMENT_NOT_FOUND("payment_not_found"),

  /** The key is in use or bound to different payment details. */
  IDEMPOTENCY_KEY_CONFLICT("idempotency_key_conflict"),

  /** No additional payment keys can be registered. */
  IDEMPOTENCY_CAPACITY_EXCEEDED("idempotency_capacity_exceeded"),

  /** The gateway could not confirm the bank decision. Authorization may have occurred. */
  ACQUIRING_BANK_UNAVAILABLE("acquiring_bank_unavailable"),

  /** An unexpected gateway failure prevented the request from completing. */
  INTERNAL_ERROR("internal_error");

  private final String value;

  ErrorCode(String value) {
    this.value = value;
  }

  /** @return the API value used in JSON, independent of the Java enum name */
  @JsonValue
  public String getValue() {
    return value;
  }
}
