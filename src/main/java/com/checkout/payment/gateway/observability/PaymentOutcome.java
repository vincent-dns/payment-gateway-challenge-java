package com.checkout.payment.gateway.observability;

/** Values of the {@code outcome} tag on the {@code payments.processed} counter. */
public enum PaymentOutcome {

  /** The acquiring bank approved the payment. */
  AUTHORIZED("Authorized"),
  /** The acquiring bank explicitly declined the payment. */
  DECLINED("Declined"),
  /** The gateway rejected the request before contacting the bank. */
  REJECTED("Rejected"),
  /** A failed call or invalid response leaves the authorization outcome uncertain. */
  BANK_ERROR("BankError");

  private final String tagValue;

  PaymentOutcome(String tagValue) {
    this.tagValue = tagValue;
  }

  /** @return the stable {@code outcome} tag value used in monitoring queries */
  public String tagValue() {
    return tagValue;
  }
}
