package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonValue;

public enum ErrorCode {

  INVALID_REQUEST("invalid_request"),

  INVALID_PAYMENT_ID("invalid_payment_id"),

  PAYMENT_NOT_FOUND("payment_not_found"),

  IDEMPOTENCY_KEY_CONFLICT("idempotency_key_conflict"),

  ACQUIRING_BANK_UNAVAILABLE("acquiring_bank_unavailable"),

  INTERNAL_ERROR("internal_error");

  private final String value;

  ErrorCode(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }
}
