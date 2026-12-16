package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.client.BankErrorType;
import java.util.Objects;
import lombok.Getter;

/**
 * Indicates that the gateway could not obtain a complete authorization result.
 * The cause may contain bank response data and must stay out of public responses and logs.
 */
@Getter
public class AcquiringBankException extends RuntimeException {

  private final BankErrorType errorType;

  public AcquiringBankException(BankErrorType errorType, String message) {
    this(errorType, message, null);
  }

  public AcquiringBankException(BankErrorType errorType, String message, Throwable cause) {
    super(message, cause);
    this.errorType = Objects.requireNonNull(errorType, "errorType");
  }
}
