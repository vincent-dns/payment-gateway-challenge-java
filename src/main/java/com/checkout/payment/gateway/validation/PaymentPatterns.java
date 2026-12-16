package com.checkout.payment.gateway.validation;

/** Field formats shared by HTTP payment requests and bank authorization requests. */
public final class PaymentPatterns {

  public static final String CARD_NUMBER = "\\d{14,19}";
  public static final String CURRENCY = "USD|GBP|EUR";
  public static final String CVV = "\\d{3,4}";

  private PaymentPatterns() {}
}
