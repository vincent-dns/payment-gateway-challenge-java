package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import java.util.List;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RejectedResponse {

  PaymentStatus status;

  List<String> errors;

  public static RejectedResponse of(List<String> errors) {
    return new RejectedResponse(PaymentStatus.REJECTED, List.copyOf(errors));
  }

}
