package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.merchant.MerchantResolver;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.service.PaymentService;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** Resolves the current merchant and delegates payment operations to the service. */
@RestController
@RequiredArgsConstructor
public class PaymentController implements PaymentApi {

  private final PaymentService paymentService;

  private final MerchantResolver merchantResolver;

  @Override
  public ResponseEntity<PaymentResponse> getPayment(UUID id) {
    String merchantId = merchantResolver.currentMerchantId();
    return ResponseEntity.ok(paymentService.getPayment(merchantId, id));
  }

  @Override
  public ResponseEntity<PaymentResponse> processPayment(
      String idempotencyKey, PaymentRequest request) {
    String merchantId = merchantResolver.currentMerchantId();
    PaymentResponse response = paymentService.processPayment(merchantId, request, idempotencyKey);
    URI location = URI.create(PaymentApi.BASE_PATH + "/" + response.getId());
    return ResponseEntity.created(location).body(response);
  }
}
