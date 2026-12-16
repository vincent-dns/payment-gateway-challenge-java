package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.model.PaymentRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.YearMonth;

/**
 * Implements {@link ValidExpiryDate} by combining the expiry year and month
 * of a {@link PaymentRequest} into a {@link YearMonth}. The expiry must be
 * strictly later than the current month according to the injected clock.
 */
public class ExpiryDateValidator implements ConstraintValidator<ValidExpiryDate, PaymentRequest> {

  private final Clock clock;

  /**
   * Creates a validator that uses the supplied clock to determine the current month.
   *
   * @param clock the source of the current time and time zone
   */
  public ExpiryDateValidator(Clock clock) {
    this.clock = clock;
  }

  /**
   * Checks the combined expiry date and reports a violation on {@code expiryYear}
   * for the current month or any earlier month.
   *
   * <p>A null request is skipped. Missing or out-of-range fields are left to
   * field-level constraints to avoid duplicate validation errors.
   *
   * @param request the payment request to validate
   * @param context the validation context used to report the violation
   * @return {@code true} if the expiry is in the future or the check is skipped,
   *     otherwise {@code false}
   */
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
    boolean valid = YearMonth.of(year, month).isAfter(YearMonth.now(clock));
    if (!valid) {
      context.disableDefaultConstraintViolation();
      context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("expiryYear")
          .addConstraintViolation();
    }
    return valid;
  }
}
