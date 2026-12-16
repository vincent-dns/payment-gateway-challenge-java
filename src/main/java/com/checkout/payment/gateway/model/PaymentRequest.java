package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.util.CardNumbers;
import com.checkout.payment.gateway.validation.ValidExpiryDate;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Setter
@Getter
@ValidExpiryDate
@ToString(onlyExplicitlyIncluded = true)
public final class PaymentRequest {

  @NotBlank(message = "card_number is required")
  @Pattern(regexp = "\\d{14,19}", message = "card_number must be 14-19 numeric characters")
  @JsonProperty("card_number")
  private String cardNumber;

  @ToString.Include
  @Min(value = 1, message = "expiry_month must be between 1 and 12")
  @Max(value = 12, message = "expiry_month must be between 1 and 12")
  @NotNull(message = "expiry_month is required")
  @JsonProperty("expiry_month")
  private Integer expiryMonth;

  @ToString.Include
  @NotNull(message = "expiry_year is required")
  @JsonProperty("expiry_year")
  private Integer expiryYear;

  @ToString.Include
  @NotBlank(message = "currency is required")
  @Pattern(regexp = "USD|GBP|EUR", message = "currency must be one of USD, GBP, EUR")
  private String currency;

  @ToString.Include
  @NotNull(message = "amount is required")
  @Positive(message = "amount must be a positive integer in minor currency units")
  private Integer amount;

  @NotBlank(message = "cvv is required")
  @Pattern(regexp = "\\d{3,4}", message = "cvv must be 3-4 numeric characters")
  private String cvv;

  @ToString.Include
  @Size(max = 50, message = "reference must be at most 50 characters")
  private String reference;

  @ToString.Include(name = "cardNumber")
  private String maskedCardNumber() {
    return CardNumbers.mask(cardNumber);
  }
}
