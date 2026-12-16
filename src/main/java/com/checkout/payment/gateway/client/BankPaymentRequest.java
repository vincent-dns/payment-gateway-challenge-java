package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.util.CardNumbers;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.ToString;
import lombok.Value;
import java.util.Locale;

@Value
@Builder
@ToString(onlyExplicitlyIncluded = true)
public class BankPaymentRequest {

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

  public static BankPaymentRequest from(PaymentRequest r) {
    return BankPaymentRequest.builder()
        .cardNumber(r.getCardNumber())
        .expiryDate(String.format(Locale.ROOT,"%02d/%d", r.getExpiryMonth(), r.getExpiryYear()))
        .currency(r.getCurrency())
        .amount(r.getAmount())
        .cvv(r.getCvv())
        .build();
  }

}
