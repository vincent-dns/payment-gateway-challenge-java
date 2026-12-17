package com.checkout.payment.gateway.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.checkout.payment.gateway.model.PaymentRequest;
import jakarta.validation.Configuration;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class ExpiryDateValidatorTest {

  // "Today" is fixed to 2026-06-15 (UTC)
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC);

  @Nested
  class IsValid {

    private final ExpiryDateValidator validator = new ExpiryDateValidator(FIXED_CLOCK);

    @ParameterizedTest(name = "{0}/{1} is valid")
    @CsvSource({
        "7, 2026",    // next month
        "1, 2027",    // next year
        "12, 2035"    // far future
    })
    void acceptsFutureMonths(int month, int year) {
      ConstraintValidatorContext context =
          mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);

      assertThat(validator.isValid(request(month, year), context)).isTrue();
      verify(context, never()).buildConstraintViolationWithTemplate(anyString());
    }

    @ParameterizedTest(name = "{0}/{1} is not in the future")
    @CsvSource({
        "6, 2026",    // current month
        "5, 2026",    // previous month
        "12, 2025",   // December last year (year boundary)
        "6, 2025"     // same month last year
    })
    void rejectsCurrentAndPastMonths(int month, int year) {
      ConstraintValidatorContext context =
          mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);

      assertThat(validator.isValid(request(month, year), context)).isFalse();
    }

    @Test
    void leavesNullRequestToOtherConstraints() {
      assertThat(validator.isValid(null, null)).isTrue();
    }

    @ParameterizedTest(name = "month={0}, year={1} is left to field constraints")
    @CsvSource(value = {
        "null, 2030",
        "6, null",
        "0, 2030",
        "13, 2030",
        "6, 30",
        "6, 2000000000"   // outside the range supported by YearMonth; must not throw
    }, nullValues = "null")
    void leavesMissingOrOutOfRangeValuesToFieldConstraints(Integer month, Integer year) {
      assertThat(validator.isValid(request(month, year), null)).isTrue();
    }
  }

  @Nested
  class WithRealValidator {

    private final Validator validator = buildValidator(FIXED_CLOCK);

    @Test
    void reportsExpiredCardOnExpiryYearField() {
      Set<ConstraintViolation<PaymentRequest>> violations =
          validator.validate(validRequest(5, 2026));

      assertThat(violations).hasSize(1);
      ConstraintViolation<PaymentRequest> violation = violations.iterator().next();
      assertThat(violation.getPropertyPath().toString()).isEqualTo("expiryYear");
      assertThat(violation.getMessage()).contains("future");
    }

    @Test
    void rejectsCardExpiringThisMonth() {
      assertThat(validator.validate(validRequest(6, 2026)))
          .extracting(ConstraintViolation::getMessage)
          .containsExactly("Card expiry date must be in the future");
    }

    @Test
    void twoDigitYearIsReportedAsFormatErrorNotExpiry() {
      Set<ConstraintViolation<PaymentRequest>> violations = validator.validate(validRequest(6, 30));

      assertThat(violations).extracting(ConstraintViolation::getMessage)
          .containsExactly("expiry_year must be a 4-digit year");
    }

    @Test
    void hugeYearIsRejectedWithoutThrowing() {
      Set<ConstraintViolation<PaymentRequest>> violations =
          validator.validate(validRequest(6, 2_000_000_000));

      assertThat(violations).extracting(ConstraintViolation::getMessage)
          .containsExactly("expiry_year must be a 4-digit year");
    }

    @Test
    void missingMonthIsReportedOnlyOnce() {
      Set<ConstraintViolation<PaymentRequest>> violations =
          validator.validate(validRequest(null, 2030));

      assertThat(violations).extracting(ConstraintViolation::getMessage)
          .containsExactly("expiry_month is required");
    }
  }

  // ---------- helpers ----------

  private static PaymentRequest request(Integer month, Integer year) {
    PaymentRequest request = new PaymentRequest();
    request.setExpiryMonth(month);
    request.setExpiryYear(year);
    return request;
  }

  /** All other fields are valid; only the expiry date comes from the arguments. */
  private static PaymentRequest validRequest(Integer month, Integer year) {
    PaymentRequest request = request(month, year);
    request.setCardNumber("2222405343248877");
    request.setCurrency("GBP");
    request.setAmount(100L);
    request.setCvv("123");
    return request;
  }

  /** Builds a real Validator whose ExpiryDateValidator uses the given fixed Clock. */
  private static Validator buildValidator(Clock clock) {
    Configuration<?> configuration = Validation.byDefaultProvider().configure();
    ConstraintValidatorFactory defaultFactory =
        configuration.getDefaultConstraintValidatorFactory();

    ConstraintValidatorFactory factory = new ConstraintValidatorFactory() {
      @Override
      @SuppressWarnings("unchecked")
      public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
        if (key == ExpiryDateValidator.class) {
          return (T) new ExpiryDateValidator(clock);
        }
        return defaultFactory.getInstance(key);
      }

      @Override
      public void releaseInstance(ConstraintValidator<?, ?> instance) {
        defaultFactory.releaseInstance(instance);
      }
    };

    return configuration.constraintValidatorFactory(factory).buildValidatorFactory().getValidator();
  }

}
