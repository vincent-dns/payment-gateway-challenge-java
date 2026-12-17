package com.checkout.payment.gateway.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Value;

/** Describes an API failure. Payment validation errors use {@link RejectedResponse}. */
@Value
public class ErrorResponse {

  /** Machine-readable category for client-side error handling. */
  @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
  ErrorCode code;

  /** Human-readable explanation intended for the merchant. */
  @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
  String message;
}
