package com.checkout.payment.gateway.model;

import lombok.Value;

/** Describes an API failure. Payment validation errors use {@link RejectedResponse}. */
@Value
public class ErrorResponse {

  /** Machine-readable category for client-side error handling. */
  ErrorCode code;

  /** Human-readable explanation intended for the merchant. */
  String message;
}
