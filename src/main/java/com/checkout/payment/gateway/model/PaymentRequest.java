package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.util.CardNumbers;
import com.checkout.payment.gateway.validation.PaymentPatterns;
import com.checkout.payment.gateway.validation.ValidExpiryDate;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Carries card details for validation and authorization. The amount is expressed
 * in the smallest unit of the requested currency.
 */
@Setter
@Getter
@ValidExpiryDate
@ToString(onlyExplicitlyIncluded = true)
public final class PaymentRequest {

  /** Write-only JSON string containing 14 to 19 digits. */
  @NotBlank(message = "card_number is required")
  @Pattern(regexp = PaymentPatterns.CARD_NUMBER,
      message = "card_number must be 14-19 numeric characters")
  @JsonProperty(value = "card_number", access = JsonProperty.Access.WRITE_ONLY)
  @JsonDeserialize(using = CardDigitsDeserializer.class)
  private String cardNumber;

  /** Calendar month from 1 to 12, validated with the year by {@link ValidExpiryDate}. */
  @ToString.Include
  @Min(value = 1, message = "expiry_month must be between 1 and 12")
  @Max(value = 12, message = "expiry_month must be between 1 and 12")
  @NotNull(message = "expiry_month is required")
  @JsonProperty("expiry_month")
  @JsonDeserialize(using = ExpiryPartDeserializer.class)
  private Integer expiryMonth;

  /** Four-digit year that must form a strictly future month with {@code expiryMonth}. */
  @ToString.Include
  @NotNull(message = "expiry_year is required")
  @Min(value = 1000, message = "expiry_year must be a 4-digit year")
  @Max(value = 9999, message = "expiry_year must be a 4-digit year")
  @JsonProperty("expiry_year")
  @JsonDeserialize(using = ExpiryPartDeserializer.class)
  private Integer expiryYear;

  /** Supported ISO 4217 currency code for the payment. */
  @ToString.Include
  @NotNull(message = "currency is required")
  @Size(min = 3, max = 3, message = "currency must be a 3-character ISO 4217 code")
  @Pattern(regexp = PaymentPatterns.CURRENCY, message = "currency must be one of USD, GBP, EUR")
  private String currency;

  /** Positive integer in minor units. For example, GBP 10.50 is submitted as 1050. */
  @ToString.Include
  @NotNull(message = "amount is required")
  @Positive(message = "amount must be a positive integer in minor currency units")
  @JsonDeserialize(using = AmountDeserializer.class)
  private Long amount;

  /** Write-only verification code supplied as a string to preserve leading zeros. */
  @NotBlank(message = "cvv is required")
  @Pattern(regexp = PaymentPatterns.CVV, message = "cvv must be 3-4 numeric characters")
  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  @JsonDeserialize(using = CardDigitsDeserializer.class)
  private String cvv;

  /** Optional merchant reference returned with the processed payment. */
  @ToString.Include
  @Size(max = 50, message = "reference must be at most 50 characters")
  private String reference;

  /** @return the masked card number for logs, or {@code null} for an invalid format */
  @ToString.Include(name = "cardNumber")
  private String maskedCardNumber() {
    return CardNumbers.mask(cardNumber);
  }

  /** Require strings so that leading zeros in card numbers and CVVs are preserved. */
  static final class CardDigitsDeserializer extends JsonDeserializer<String> {
    /** Reads a JSON string. Field validation checks the digit count and format. */
    @Override
    public String deserialize(JsonParser parser, DeserializationContext context)
        throws IOException {
      if (!parser.hasToken(JsonToken.VALUE_STRING)) {
        return context.reportInputMismatch(String.class, "Card details must be JSON strings");
      }
      return parser.getText();
    }
  }

  /** Validate the token type before applying the month and year range constraints. */
  static final class ExpiryPartDeserializer extends JsonDeserializer<Integer> {
    /** Reads a month or year without converting strings or truncating decimals. */
    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context)
        throws IOException {
      if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
        return context.reportInputMismatch(Integer.class, "Expiry fields must be JSON integers");
      }
      return parser.getIntValue();
    }
  }

  /** Reject non-integer JSON tokens before Jackson can truncate minor units. */
  static final class AmountDeserializer extends JsonDeserializer<Long> {
    /** Reads a signed 64-bit JSON integer. Field validation enforces positivity. */
    @Override
    public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
      if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
        return context.reportInputMismatch(Long.class, "amount must be a JSON integer");
      }
      return parser.getLongValue();
    }
  }
}
