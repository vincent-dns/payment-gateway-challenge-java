package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentRepository;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class PaymentService {

  private final PaymentRepository paymentRepository;

  public PaymentService(PaymentRepository paymentRepository) {
    this.paymentRepository = Objects.requireNonNull(paymentRepository);
  }

  public PaymentResponse getPayment(UUID id) {
    log.debug("Requesting access to to payment with ID {}", id);
    Payment payment = paymentRepository.get(id)
        .orElseThrow(() -> new PaymentNotFoundException(id));
    return PaymentResponse.from(payment);
  }

  public PaymentResponse processPayment(PaymentRequest request, String idempotencyKey) {
    return null;
  }

//  public UUID processPayment(PaymentRequest request) {
//    return UUID.randomUUID();
//  }
}
