package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.model.PaymentRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.YearMonth;

public class ExpiryDateValidator implements ConstraintValidator<ValidExpiryDate, PaymentRequest> {

  private final Clock clock;

  public ExpiryDateValidator(Clock clock) {
    this.clock = clock;
  }

  @Override
  public boolean isValid(PaymentRequest request, ConstraintValidatorContext context) {
    if (request == null) {
      return true;
    }
    Integer month = request.getExpiryMonth();
    Integer year = request.getExpiryYear();
    if (month == null || year == null || month < 1 || month > 12 || year < 1000 || year > 9999) {
      return true;
    }
    boolean valid = !YearMonth.of(year, month).isBefore(YearMonth.now(clock));
    if (!valid) {
      context.disableDefaultConstraintViolation();
      context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("expiryYear")
          .addConstraintViolation();
    }
    return valid;
  }
}
