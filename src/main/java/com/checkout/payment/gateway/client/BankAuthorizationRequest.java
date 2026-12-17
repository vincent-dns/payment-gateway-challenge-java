package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.util.CardNumbers;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.YearMonth;
import java.util.Objects;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;

/**
 * Immutable card details and amount submitted to an acquiring bank.
 *
 * <p>Callers validate card details, expiry and supported currencies before construction.
 * The builder requires non-null fields and a positive amount in minor currency units.
 * Only bank adapters should read the full card number and CVV.
 */
@Value
@ToString(onlyExplicitlyIncluded = true)
public class BankAuthorizationRequest {

  @JsonIgnore
  String cardNumber;

  @JsonIgnore
  YearMonth expiryDate;

  @ToString.Include
  String currency;

  @ToString.Include
  long amount;

  @JsonIgnore
  String cvv;

  /**
   * Creates an authorization request from validated payment details.
   *
   * @param cardNumber 14 to 19 digits
   * @param expiryDate card expiry month with a four-digit year
   * @param currency supported three-letter currency code
   * @param amount positive amount in minor currency units
   * @param cvv three or four digits, including any leading zeros
   * @throws NullPointerException if the card number, expiry date, currency or CVV is null
   * @throws IllegalArgumentException if the amount is omitted or non-positive
   */
  @Builder
  private BankAuthorizationRequest(String cardNumber, YearMonth expiryDate,
      String currency, long amount, String cvv) {
    this.cardNumber = Objects.requireNonNull(cardNumber, "cardNumber");
    this.expiryDate = Objects.requireNonNull(expiryDate, "expiryDate");
    this.currency = Objects.requireNonNull(currency, "currency");
    this.cvv = Objects.requireNonNull(cvv, "cvv");
    if (amount <= 0) {
      throw new IllegalArgumentException("Amount must be positive");
    }
    this.amount = amount;
  }

  @ToString.Include(name = "cardNumber")
  private String maskedCardNumber() {
    return CardNumbers.mask(cardNumber);
  }

  /** Hides all fields, including incomplete or unvalidated card data. */
  public static class BankAuthorizationRequestBuilder {
    @Override
    public String toString() {
      return "BankAuthorizationRequestBuilder[redacted]";
    }
  }
}
