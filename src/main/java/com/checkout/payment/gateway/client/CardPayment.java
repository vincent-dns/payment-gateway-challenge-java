package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.util.CardNumbers;
import lombok.Builder;
import lombok.NonNull;
import lombok.ToString;
import lombok.Value;
import java.time.YearMonth;

@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
public class CardPayment {

  @NonNull
  String cardNumber;

  @ToString.Include
  @NonNull
  YearMonth expiryDate;

  @ToString.Include
  @NonNull
  String currency;

  @ToString.Include
  long amount;

  @NonNull
  String cvv;

  @ToString.Include(name = "cardNumber")
  private String maskedCardNumber() {
    return CardNumbers.mask(cardNumber);
  }
}
