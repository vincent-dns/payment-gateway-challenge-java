package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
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
  @Schema(implementation = String.class, requiredMode = Schema.RequiredMode.REQUIRED,
      allowableValues = {"Rejected"})
  PaymentStatus status;

  /** Immutable list of request parsing or validation errors. */
  @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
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
