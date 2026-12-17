package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.RejectedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

/** Defines the merchant-facing JSON contract for payment creation and lookup. */
@ApiResponse(responseCode = "406", description = "JSON is not acceptable", content = @Content)
@ApiResponse(responseCode = "500", description = "Unexpected gateway failure",
    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RequestMapping(value = PaymentApi.BASE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
public interface PaymentApi {

  String BASE_PATH = "/api/v1/payments";

  /**
   * Retrieves a payment for the current merchant without contacting the bank.
   * Missing payments and payments owned by other merchants both return HTTP 404.
   *
   * @param id gateway-generated payment identifier
   * @return the stored decision and masked card details
   */
  @Operation(summary = "Retrieve a payment by its gateway ID")
  @ApiResponse(responseCode = "200", description = "Stored approval or decline",
      content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
  @ApiResponse(responseCode = "400", description = "Invalid payment ID",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @ApiResponse(responseCode = "404", description = "Payment not found for the current merchant",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @GetMapping("/{id}")
  ResponseEntity<PaymentResponse> getPayment(@PathVariable("id") UUID id);

  /**
   * Creates a payment or replays a completed decision for the current merchant.
   * Use the same key from the first attempt through all matching retries.
   * Without a key or after expiry, a submission can trigger a new authorization.
   *
   * @param idempotencyKey optional UUID identifying one payment intent
   * @param request the merchant's payment details
   * @return the decision and a root-relative Location for {@link #getPayment(UUID)}
   */
  @Operation(summary = "Create a payment or replay a previous decision")
  @ApiResponse(responseCode = "201", description = "Approved or declined payment",
      headers = @Header(name = "Location", description = "Root-relative payment lookup path",
          required = true, schema = @Schema(type = "string", format = "uri-reference")),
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
  ResponseEntity<PaymentResponse> processPayment(
      @Parameter(description = "Reuse one UUID for matching retries within the retention window "
          + "(24 hours by default). After expiry the same key may authorize a new payment.",
          schema = @Schema(type = "string", format = "uuid"))
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody PaymentRequest request);
}
