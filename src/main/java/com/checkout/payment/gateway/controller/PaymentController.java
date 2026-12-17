package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.RejectedResponse;
import com.checkout.payment.gateway.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
 * Payment creation supports optional idempotency within one running gateway
 * instance. Other instances do not share keys, and a restart clears them.
 * Spring MVC checks the requested response format before invoking either endpoint.
 */
@RestController
@ApiResponse(responseCode = "406", description = "JSON is not acceptable", content = @Content)
@ApiResponse(responseCode = "500", description = "Unexpected gateway failure",
    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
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
  @Operation(summary = "Retrieve a payment by its gateway ID")
  @ApiResponse(responseCode = "200", description = "Stored approval or decline",
      content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
  @ApiResponse(responseCode = "400", description = "Invalid payment ID",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "404", description = "Payment not found",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @GetMapping("/{id}")
  public ResponseEntity<PaymentResponse> getPayment(@PathVariable UUID id) {
    return ResponseEntity.ok(paymentService.getPayment(id));
  }

  /**
   * Submits a validated card payment for authorization and returns the bank decision.
   *
   * <p>Without an {@code Idempotency-Key}, each valid submission starts a separate
   * authorization. To retry one payment intent, send the same key on every attempt,
   * including the first. Invalid payment data, malformed keys and repeated key
   * headers result in HTTP 400 before the bank is contacted.
   *
   * <p>Every retry must pass validation. The gateway compares the card number,
   * expiry date, currency, amount and merchant reference. The CVV is validated
   * but excluded from this comparison. A matching retry of a completed payment
   * returns the original approval or decline and payment ID without contacting
   * the bank again.
   *
   * <p>After a connection pool timeout, a matching retry may start a new
   * authorization. If the previous outcome is uncertain, the gateway returns
   * an error without resubmitting. Changing the key could cause a second charge.
   *
   * @param idempotencyKey optional single UUID in {@code 8-4-4-4-12} hexadecimal
   *     format, compared case-insensitively
   * @param request the merchant's JSON payment request
   * @return HTTP 201 with the payment details and a {@code Location} header
   *     pointing to the resource served by {@link #getPayment(UUID)}
   * @throws com.checkout.payment.gateway.exception.InvalidIdempotencyKeyException
   *     if the key is malformed or repeated (HTTP 400)
   * @throws com.checkout.payment.gateway.exception.IdempotencyKeyConflictException
   *     if the key is bound to different details or is still being processed (HTTP 409)
   * @throws com.checkout.payment.gateway.idempotency.IdempotencyStore.CapacityExceededException
   *     if the store cannot accept a new key (HTTP 503). Existing keys remain usable.
   * @throws com.checkout.payment.gateway.exception.AcquiringBankException
   *     if authorization fails or a previous bank error is replayed
   */
  @Operation(summary = "Create a payment or replay a previous decision")
  @ApiResponse(responseCode = "201", description = "Approved or declined payment",
      headers = @Header(name = "Location", description = "URL for retrieving this payment",
          required = true, schema = @Schema(type = "string", format = "uri")),
      content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
  @ApiResponse(responseCode = "400", description = "Invalid payment or idempotency key",
      content = @Content(schema = @Schema(implementation = RejectedResponse.class)))
  @ApiResponse(responseCode = "409", description = "Key in progress or payment details differ",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "415", description = "The request body must be application/json",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "502", description = "Bank communication or protocol failure",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "503", description = "Bank, connection pool or key store unavailable",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "504", description = "Bank connection or response timed out",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<PaymentResponse> processPayment(
      @Parameter(description = "One UUID per payment intent. Reuse it for matching retries.",
          schema = @Schema(type = "string", format = "uuid"))
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody PaymentRequest request) {
    PaymentResponse response = paymentService.processPayment(request, idempotencyKey);
    URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
        .pathSegment(response.getId().toString())
        .build().toUri();
    return ResponseEntity.created(location).body(response);
  }
}
