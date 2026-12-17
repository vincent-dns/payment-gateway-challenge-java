package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.idempotency.IdempotencyStore;
import com.checkout.payment.gateway.model.ErrorCode;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.RejectedResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.checkout.payment.gateway.observability.PaymentOutcome;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps gateway exceptions to HTTP responses and counts requests rejected
 * during JSON parsing or validation.
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class CommonExceptionHandler {

  private static final Pattern SAFE_FIELD_NAME = Pattern.compile("[A-Za-z_]{1,64}");

  private final PaymentMetrics paymentMetrics;

  @ExceptionHandler(PaymentNotFoundException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(PaymentNotFoundException e) {
    return error(HttpStatus.NOT_FOUND, ErrorCode.PAYMENT_NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<RejectedResponse> handleValidation(MethodArgumentNotValidException ex) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    List<String> errors = ex.getBindingResult().getAllErrors().stream()
        .map(DefaultMessageSourceResolvable::getDefaultMessage)
        .toList();
    return ResponseEntity.badRequest().body(RejectedResponse.of(errors));
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
    return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_PAYMENT_ID,
        "Payment id must be a valid UUID");
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<RejectedResponse> handleUnreadable(HttpMessageNotReadableException e) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    Throwable cause = e.getMostSpecificCause();
    log.warn("Rejected payment request: unreadable body ({})", cause.getClass().getSimpleName());
    return ResponseEntity.badRequest().body(RejectedResponse.of(List.of(requestError(cause))));
  }

  /** Only echo short field names without digits, punctuation or control characters. */
  private static String requestError(Throwable cause) {
    if (cause instanceof UnrecognizedPropertyException unknown) {
      String field = unknown.getPropertyName();
      return field != null && SAFE_FIELD_NAME.matcher(field).matches()
          ? "Unknown field: " + field : "Unknown field in payment request";
    }
    return "Malformed request body";
  }

  @ExceptionHandler(InvalidIdempotencyKeyException.class)
  public ResponseEntity<RejectedResponse> handleInvalidKey(InvalidIdempotencyKeyException e) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    return ResponseEntity.badRequest().body(RejectedResponse.of(List.of(e.getMessage())));
  }

  @ExceptionHandler(IdempotencyStore.CapacityExceededException.class)
  public ResponseEntity<ErrorResponse> handleCapacityExceeded() {
    return error(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.IDEMPOTENCY_CAPACITY_EXCEEDED,
        "Cannot accept new idempotency keys");
  }

  @ExceptionHandler(IdempotencyKeyConflictException.class)
  public ResponseEntity<ErrorResponse> handleIdempotencyConflict(
      IdempotencyKeyConflictException e) {
    log.warn("Idempotency key conflict", e);
    return error(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_KEY_CONFLICT, e.getMessage());
  }

  @ExceptionHandler(AcquiringBankException.class)
  public ResponseEntity<ErrorResponse> handleAcquiringBankError(AcquiringBankException e) {
    log.error("Acquiring bank error type={}", e.getErrorType());
    HttpStatus status = switch (e.getErrorType()) {
      // Pool exhaustion is local capacity pressure, before a bank request is sent.
      case CONNECTION_POOL_TIMEOUT, UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
      case CONNECT_TIMEOUT, READ_TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
      case INVALID_REQUEST, COMMUNICATION_ERROR, INVALID_RESPONSE -> HttpStatus.BAD_GATEWAY;
    };
    return error(status, ErrorCode.ACQUIRING_BANK_UNAVAILABLE,
        "The payment outcome could not be confirmed.");
  }

  /** No response body can be sent when the client does not accept JSON. */
  @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
  public ResponseEntity<Void> handleNotAcceptable(HttpMediaTypeNotAcceptableException e) {
    return ResponseEntity.status(e.getStatusCode()).headers(e.getHeaders()).build();
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
    if (e instanceof org.springframework.web.ErrorResponse springError) {
      return ResponseEntity.status(springError.getStatusCode())
          .headers(springError.getHeaders())
          .body(new ErrorResponse(ErrorCode.INVALID_REQUEST, springError.getBody().getDetail()));
    }
    log.error("Unexpected error", e);
    return error(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
        "An unexpected error occurred");
  }

  private ResponseEntity<ErrorResponse> error(HttpStatus status, ErrorCode code, String message) {
    return ResponseEntity.status(status).body(new ErrorResponse(code, message));
  }
}
