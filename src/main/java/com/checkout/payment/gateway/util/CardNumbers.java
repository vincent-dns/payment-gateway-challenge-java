package com.checkout.payment.gateway.util;

/**
 * Helpers for handling card numbers (PANs) safely.
 */
public final class CardNumbers {

  private static final int VISIBLE_DIGITS = 4;

  private static final String MASK_PREFIX = "****";

  private CardNumbers() {}

  public static String lastFour(String cardNumber) {
    if (cardNumber == null || cardNumber.length() < VISIBLE_DIGITS) {
      throw new IllegalArgumentException("Card number must have at least 4 characters");
    }
    return cardNumber.substring(cardNumber.length() - VISIBLE_DIGITS);
  }

  public static String mask(String cardNumber) {
    return cardNumber == null || cardNumber.length() < VISIBLE_DIGITS
        ? null
        : MASK_PREFIX + lastFour(cardNumber);
  }
}
