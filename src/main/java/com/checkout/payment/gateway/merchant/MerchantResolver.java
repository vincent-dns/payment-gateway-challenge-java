package com.checkout.payment.gateway.merchant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MerchantResolver {

  private final String merchantId;

  public MerchantResolver(@Value("${gateway.merchant-id:demo-merchant}") String merchantId) {
    if (merchantId == null || merchantId.isBlank()) {
      throw new IllegalArgumentException("gateway.merchant-id must not be blank");
    }
    this.merchantId = merchantId;
  }

  public String currentMerchantId() {
    return merchantId;
  }

}
