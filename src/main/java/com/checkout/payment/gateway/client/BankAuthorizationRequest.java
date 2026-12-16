package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.util.CardNumbers;
import com.checkout.payment.gateway.validation.PaymentPatterns;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.YearMonth;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;

/**
 * Immutable card details and amount submitted to an acquiring bank.
 *
 * <p>Construction validates field formats and the amount. The gateway checks
 * whether the card has expired using its configured clock before submission.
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
   * @param cardNumber 14 to 19 digits
   * @param expiryDate card expiry month with a four-digit year
   * @param currency supported three-letter currency code
   * @param amount positive amount in minor currency units
   * @param cvv three or four digits, including any leading zeros
   * @throws IllegalArgumentException if a required value is missing or invalid
   */
  @Builder
  private BankAuthorizationRequest(String cardNumber, YearMonth expiryDate,
      String currency, long amount, String cvv) {
    if (cardNumber == null || !cardNumber.matches(PaymentPatterns.CARD_NUMBER)) {
      throw new IllegalArgumentException("Card number must contain 14 to 19 digits");
    }
    if (expiryDate == null || expiryDate.getYear() < 1000 || expiryDate.getYear() > 9999) {
      throw new IllegalArgumentException("Expiry date requires a four-digit year");
    }
    if (currency == null || !currency.matches(PaymentPatterns.CURRENCY)) {
      throw new IllegalArgumentException("Unsupported currency");
    }
    if (amount <= 0) {
      throw new IllegalArgumentException("Amount must be positive");
    }
    if (cvv == null || !cvv.matches(PaymentPatterns.CVV)) {
      throw new IllegalArgumentException("CVV must contain three or four digits");
    }
    this.cardNumber = cardNumber;
    this.expiryDate = expiryDate;
    this.currency = currency;
    this.amount = amount;
    this.cvv = cvv;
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
