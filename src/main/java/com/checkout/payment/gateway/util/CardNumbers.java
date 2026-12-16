package com.checkout.payment.gateway.util;

import com.checkout.payment.gateway.validation.PaymentPatterns;
import java.util.regex.Pattern;

/**
 * Extracts card suffixes for payment records and masks full card numbers for logs.
 * Both operations preserve leading zeros in the last four digits.
 */
public final class CardNumbers {

  private static final int VISIBLE_DIGITS = 4;
  private static final String MASK_PREFIX = "****";
  private static final Pattern DIGITS = Pattern.compile("[0-9]+");
  private static final Pattern CARD_NUMBER = Pattern.compile(PaymentPatterns.CARD_NUMBER);

  private CardNumbers() {}

  /**
   * Extracts the last four digits without enforcing the length of a full card number.
   *
   * @param cardNumber a sequence of at least four ASCII digits
   * @return the four-digit suffix
   * @throws IllegalArgumentException if the input is null, too short or contains a non-digit
   */
  public static String lastFour(String cardNumber) {
    if (cardNumber == null || cardNumber.length() < VISIBLE_DIGITS
        || !DIGITS.matcher(cardNumber).matches()) {
      throw new IllegalArgumentException("Expected at least four ASCII digits");
    }
    return suffix(cardNumber);
  }

  /**
   * Masks a full card number for logging, even when called before request validation.
   * Malformed input is discarded so that no raw characters reach the log.
   *
   * @param cardNumber the untrusted card number, which may be null
   * @return {@code ****} followed by the last four digits, or {@code null} unless
   *     the input contains exactly 14 to 19 ASCII digits
   */
  public static String mask(String cardNumber) {
    return cardNumber != null && CARD_NUMBER.matcher(cardNumber).matches()
        ? MASK_PREFIX + suffix(cardNumber)
        : null;
  }

  private static String suffix(String cardNumber) {
    return cardNumber.substring(cardNumber.length() - VISIBLE_DIGITS);
  }
}
