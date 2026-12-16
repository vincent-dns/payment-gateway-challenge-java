package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.validation.ValidExpiryDate;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import java.io.Serializable;

@Setter
@Getter
@ValidExpiryDate
public final class PaymentRequest implements Serializable {

  @NotBlank
  @JsonProperty("card_number")
  @Pattern(regexp = "\\d{14,19}")
  private String cardNumber;

  @JsonProperty("card_number_last_four")
  private String cardNumberLastFour;

  @Min(1)
  @Max(12)
  @NotNull
  @JsonProperty("expiry_month")
  private Integer expiryMonth;

  @NotNull
  @JsonProperty("expiry_year")
  private Integer expiryYear;

  @NotBlank
  @Pattern(regexp = "USD|GBP|EUR")
  private String currency;

  @NotNull
  @Positive
  private Integer amount;

  @NotBlank
  @Pattern(regexp = "\\d{3,4}")
  private String cvv;

  @JsonProperty("expiry_date")
  public String getExpiryDate() {
    return String.format("%d/%d", expiryMonth, expiryYear);
  }

  @Override
  public String toString() {
    return "PostPaymentRequest{" +
        "cardNumberLastFour=" + cardNumberLastFour +
        ", expiryMonth=" + expiryMonth +
        ", expiryYear=" + expiryYear +
        ", currency='" + currency + '\'' +
        ", amount=" + amount +
        '}';
  }
}
