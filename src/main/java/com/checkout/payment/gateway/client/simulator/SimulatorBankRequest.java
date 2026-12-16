package com.checkout.payment.gateway.client.simulator;

import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.checkout.payment.gateway.util.CardNumbers;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formats the expiry date as {@code MM/yyyy} for the bank simulator.
 * Only the log representation masks the card number and omits the CVV.
 */
@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
class SimulatorBankRequest {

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

  public static class SimulatorBankRequestBuilder {
    @Override
    public String toString() {
      return "SimulatorBankRequestBuilder[redacted]";
    }
  }

  private static final DateTimeFormatter EXPIRY_FORMAT =
      DateTimeFormatter.ofPattern("MM/yyyy", Locale.ROOT);

  public static SimulatorBankRequest from(BankAuthorizationRequest payment) {
    return SimulatorBankRequest.builder()
        .cardNumber(payment.getCardNumber())
        .expiryDate(payment.getExpiryDate().format(EXPIRY_FORMAT))
        .currency(payment.getCurrency())
        .amount(payment.getAmount())
        .cvv(payment.getCvv())
        .build();
  }
}
