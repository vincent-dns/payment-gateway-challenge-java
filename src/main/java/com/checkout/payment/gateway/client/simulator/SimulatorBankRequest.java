package com.checkout.payment.gateway.client.simulator;

import com.checkout.payment.gateway.client.CardPayment;
import com.checkout.payment.gateway.util.CardNumbers;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
public class SimulatorBankRequest {

  @JsonProperty("card_number")
  String cardNumber;

  @ToString.Include
  @JsonProperty("expiry_date")
  String expiryDate;

  @ToString.Include
  String currency;

  @ToString.Include
  long amount;

  String cvv;

  @ToString.Include(name = "cardNumber")
  private String maskedCardNumber() {
    return CardNumbers.mask(cardNumber);
  }

  private static final DateTimeFormatter EXPIRY_FORMAT =
      DateTimeFormatter.ofPattern("MM/yyyy", Locale.ROOT);

  public static SimulatorBankRequest from(CardPayment payment) {
    return SimulatorBankRequest.builder()
        .cardNumber(payment.getCardNumber())
        .expiryDate(payment.getExpiryDate().format(EXPIRY_FORMAT))
        .currency(payment.getCurrency())
        .amount(payment.getAmount())
        .cvv(payment.getCvv())
        .build();
  }
}
