package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import java.util.List;

/**
 * Lists request errors detected before the gateway contacts the bank.
 */
@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RejectedResponse {

  /** Always {@link PaymentStatus#REJECTED} because authorization was never attempted. */
  PaymentStatus status;

  /** Immutable list of request parsing or validation errors. */
  List<String> errors;

  /**
   * Creates a rejection with a defensive copy of the supplied messages.
   *
   * @param errors validation or parsing messages safe to return to the merchant
   * @return a rejection without a payment identifier
   * @throws NullPointerException if the list or any message is null
   */
  public static RejectedResponse of(List<String> errors) {
    return new RejectedResponse(PaymentStatus.REJECTED, List.copyOf(errors));
  }

}
