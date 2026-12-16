package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.service.PaymentService;
import java.net.URI;
import java.util.UUID;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Handles JSON requests under {@code /api/v1/payments}.
 * Both approved and declined payments can be retrieved by their gateway ID.
 * Spring MVC checks the requested response format before invoking either endpoint.
 */
@RestController
@RequestMapping(value = "/api/v1/payments", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class PaymentController {

  private final PaymentService paymentService;

  /**
   * Retrieves a stored payment without contacting the acquiring bank.
   *
   * <p>A malformed UUID results in HTTP 400. A valid UUID with no matching
   * payment results in HTTP 404.
   *
   * @param id the gateway identifier returned when the payment was created
   * @return HTTP 200 with the stored decision and masked card details
   * @throws com.checkout.payment.gateway.exception.PaymentNotFoundException
   *     if no payment matches the identifier
   */
  @GetMapping("/{id}")
  public ResponseEntity<PaymentResponse> getPayment(@PathVariable UUID id) {
    return ResponseEntity.ok(paymentService.getPayment(id));
  }

  /**
   * Submits a validated card payment for authorization and returns the bank decision.
   *
   * <p>Malformed or invalid payment data results in HTTP 400 before the bank
   * is contacted. A bank decline creates a payment that can be retrieved later.
   *
   * @param idempotencyKey optional {@code Idempotency-Key} header. The service currently
   *     ignores this value, so repeated submissions can trigger separate authorizations.
   * @param request the merchant's JSON payment request
   * @return HTTP 201 with the payment details and a {@code Location} header
   *     pointing to the resource served by {@link #getPayment(UUID)}
   * @throws com.checkout.payment.gateway.exception.AcquiringBankException
   *     if the gateway cannot obtain a complete authorization result
   */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<PaymentResponse> processPayment(
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody PaymentRequest request) {
    PaymentResponse response = paymentService.processPayment(request, idempotencyKey);
    URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
        .pathSegment(response.getId().toString())
        .build().toUri();
    return ResponseEntity.created(location).body(response);
  }
}
