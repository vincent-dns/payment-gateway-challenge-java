package com.checkout.payment.gateway.observability;

public enum PaymentOutcome {

  AUTHORIZED("Authorized"),
  DECLINED("Declined"),
  REJECTED("Rejected"),
  BANK_ERROR("BankError");

  private final String tagValue;

  PaymentOutcome(String tagValue) {
    this.tagValue = tagValue;
  }

  public String tagValue() {
    return tagValue;
  }
}
