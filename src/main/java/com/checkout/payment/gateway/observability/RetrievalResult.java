package com.checkout.payment.gateway.observability;

/** Values of the {@code result} tag on the {@code payments.retrieved} counter. */
public enum RetrievalResult {

  /** The repository returned a payment for the requested ID. */
  FOUND("Found"),

  /** The repository contained no payment for the requested ID. */
  NOT_FOUND("NotFound");

  private final String tagValue;

  RetrievalResult(String tagValue) {
    this.tagValue = tagValue;
  }

  /** @return the stable {@code result} tag value used in monitoring queries */
  public String tagValue() {
    return tagValue;
  }
}
