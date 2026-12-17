package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.InvalidIdempotencyKeyException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.idempotency.IdempotencyStore;
import com.checkout.payment.gateway.idempotency.PaymentFingerprint;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.checkout.payment.gateway.observability.PaymentOutcome;
import com.checkout.payment.gateway.observability.RetrievalResult;
import com.checkout.payment.gateway.repository.PaymentRepository;
import com.checkout.payment.gateway.util.CardNumbers;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Requests bank authorization and stores both approvals and declines.
 * Bank errors propagate without creating a payment record.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

  private static final Pattern UUID_FORMAT = Pattern.compile(
      "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  private final PaymentRepository paymentRepository;

  private final AcquiringBankClient bankClient;

  private final PaymentMetrics paymentMetrics;

  private final Clock clock;

  private final IdempotencyStore idempotencyStore;

  private final PaymentFingerprint paymentFingerprint;

  public PaymentResponse getPayment(UUID id) {
    log.debug("Requesting access to to payment with ID {}", id);
    Optional<Payment> payment = paymentRepository.get(id);
    if (payment.isEmpty()) {
      paymentMetrics.record(RetrievalResult.NOT_FOUND);
      log.info("Payment not found id={}", id);
      throw new PaymentNotFoundException(id);
    }
    paymentMetrics.record(RetrievalResult.FOUND);
    return PaymentResponse.from(payment.get());
  }

  /**
   * Replays a completed decision for matching retries. Without a key, every
   * submission starts an independent authorization.
   *
   * @param request validated payment details
   * @param idempotencyKey optional UUID identifying one payment intent
   * @return the stored payment mapped to the API response
   */
  public PaymentResponse processPayment(PaymentRequest request, String idempotencyKey) {
    if (idempotencyKey == null) {
      return executePayment(request);
    }
    if (!UUID_FORMAT.matcher(idempotencyKey).matches()) {
      throw new InvalidIdempotencyKeyException();
    }
    return idempotencyStore.execute(UUID.fromString(idempotencyKey),
        paymentFingerprint.compute(request), () -> executePayment(request));
  }

  private PaymentResponse executePayment(PaymentRequest request) {
    BankAuthorizationRequest authorizationRequest = BankAuthorizationRequest.builder()
        .cardNumber(request.getCardNumber())
        .expiryDate(YearMonth.of(request.getExpiryYear(), request.getExpiryMonth()))
        .currency(request.getCurrency())
        .amount(request.getAmount())
        .cvv(request.getCvv())
        .build();

    BankAuthorizationResult authorizationResult;

    try {
      authorizationResult = bankClient.authorize(authorizationRequest);
    } catch (AcquiringBankException e) {
      paymentMetrics.record(PaymentOutcome.BANK_ERROR);
      throw e;
    }

    Payment payment = Payment.builder()
        .id(UUID.randomUUID())
        .status(authorizationResult.isAuthorized()
            ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED)
        .cardNumberLastFour(CardNumbers.lastFour(request.getCardNumber()))
        .expiryMonth(request.getExpiryMonth())
        .expiryYear(request.getExpiryYear())
        .currency(request.getCurrency())
        .amount(request.getAmount())
        .merchantReference(request.getReference())
        .createdAt(Instant.now(clock))
        .build();

    paymentRepository.add(payment);
    paymentMetrics.record(authorizationResult.isAuthorized()
        ? PaymentOutcome.AUTHORIZED : PaymentOutcome.DECLINED);
    return PaymentResponse.from(payment);
  }
}
