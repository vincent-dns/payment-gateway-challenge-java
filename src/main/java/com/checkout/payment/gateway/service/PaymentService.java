package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.CardPayment;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentRepository;
import java.time.YearMonth;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

  private final PaymentRepository paymentRepository;

  private final AcquiringBankClient bankClient;

  public PaymentResponse getPayment(UUID id) {
    log.debug("Requesting access to to payment with ID {}", id);
    Payment payment = paymentRepository.get(id)
        .orElseThrow(() -> new PaymentNotFoundException(id));
    return PaymentResponse.from(payment);
  }

  public PaymentResponse processPayment(PaymentRequest request, String idempotencyKey) {
    CardPayment cardPayment = CardPayment.builder()
        .cardNumber(request.getCardNumber())
        .expiryDate(YearMonth.of(request.getExpiryYear(), request.getExpiryMonth()))
        .currency(request.getCurrency())
        .amount(request.getAmount())
        .cvv(request.getCvv())
        .build();

    BankAuthorizationResult authorization = bankClient.authorize(cardPayment);

    return null;
  }
}
