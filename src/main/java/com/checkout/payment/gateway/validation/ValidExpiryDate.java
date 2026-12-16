package com.checkout.payment.gateway.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires a payment request's expiry month and year to form a date strictly
 * later than the current year and month, as determined by the configured clock.
 *
 * <p>Field constraints handle missing or out-of-range values. For a current
 * or past expiry month, {@link ExpiryDateValidator} reports the violation
 * on {@code expiryYear}.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ExpiryDateValidator.class)
public @interface ValidExpiryDate {

  /** @return the message template for an invalid expiry date */
  String message() default "Card expiry date must be in the future";

  /** @return the validation groups to which this constraint belongs */
  Class<?>[] groups() default {};

  /** @return the metadata types associated with this constraint */
  Class<? extends Payload>[] payload() default {};

}
