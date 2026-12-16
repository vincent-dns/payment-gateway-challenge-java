package com.checkout.payment.gateway.util;

public final class CardNumbers {

  private CardNumbers() {}

  public static String lastFour(String cardNumber) {
    return cardNumber.substring(cardNumber.length() - 4);
  }

  public static String mask(String cardNumber) {
    return cardNumber == null || cardNumber.length() < 4 ? null : "****" + lastFour(cardNumber);
  }
}
