package com.checkout.payment.gateway.observability;

public enum RetrievalResult {

  FOUND("Found"),

  NOT_FOUND("NotFound");

  private final String tagValue;

  RetrievalResult(String tagValue) {
    this.tagValue = tagValue;
  }

  public String tagValue() {
    return tagValue;
  }
}
