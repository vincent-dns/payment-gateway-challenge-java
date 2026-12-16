package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.model.ErrorCode;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.RejectedResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.checkout.payment.gateway.observability.PaymentOutcome;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.List;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class CommonExceptionHandler {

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
    return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_PAYMENT_ID, "Payment id must be a valid UUID");
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<RejectedResponse> handleUnreadable(HttpMessageNotReadableException e) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    log.warn("Rejected payment request: malformed request body ({})", e.getClass().getSimpleName());
    return ResponseEntity.badRequest().body(RejectedResponse.of(List.of("Malformed request body")));
  }

  @ExceptionHandler(IdempotencyKeyConflictException.class)
  public ResponseEntity<ErrorResponse> handleIdempotencyConflict(IdempotencyKeyConflictException e) {
    log.warn("Idempotency key conflict", e);
    return error(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_KEY_CONFLICT, e.getMessage());
  }

  @ExceptionHandler(AcquiringBankException.class)
  public ResponseEntity<ErrorResponse> handleAcquiringBankError(AcquiringBankException e) {
    log.error("Acquiring bank error", e);
    return error(HttpStatus.BAD_GATEWAY, ErrorCode.ACQUIRING_BANK_UNAVAILABLE, "Payment could not be processed due to an upstream error. Please retry later.");
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
    if (e instanceof org.springframework.web.ErrorResponse springError) {
      return ResponseEntity.status(springError.getStatusCode())
          .body(new ErrorResponse(ErrorCode.INVALID_REQUEST, springError.getBody().getDetail()));
    }
    log.error("Unexpected error", e);
    return error(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, "An unexpected error occurred");
  }

  private ResponseEntity<ErrorResponse> error(HttpStatus status, ErrorCode code, String message) {
    return ResponseEntity.status(status).body(new ErrorResponse(code, message));
  }
}
