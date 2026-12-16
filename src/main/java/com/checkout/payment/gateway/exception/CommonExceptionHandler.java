package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.RejectedResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.checkout.payment.gateway.observability.PaymentOutcome;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.List;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class CommonExceptionHandler {

  private final PaymentMetrics paymentMetrics;

  @ExceptionHandler(EventProcessingException.class)
  public ResponseEntity<ErrorResponse> handleException(EventProcessingException e) {
    log.error("Exception happened", e);
    return new ResponseEntity<>(new ErrorResponse("Page not found"), HttpStatus.NOT_FOUND);
  }

  @ExceptionHandler(PaymentNotFoundException.class)
  public ResponseEntity<ErrorResponse> handleNotFound(PaymentNotFoundException e) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<RejectedResponse> handleValidation(MethodArgumentNotValidException ex) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    List<String> errors = ex.getBindingResult().getAllErrors().stream()
        .map(e -> e instanceof FieldError fe ? fe.getField() + ": " + fe.getDefaultMessage()
            : e.getDefaultMessage())
        .toList();
    return ResponseEntity.badRequest().body(new RejectedResponse(PaymentStatus.REJECTED, errors));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<RejectedResponse> handleUnreadable(HttpMessageNotReadableException ex) {
    paymentMetrics.record(PaymentOutcome.REJECTED);
    log.info("Rejected payment request: malformed request body", ex);
    return ResponseEntity.badRequest()
        .body(new RejectedResponse(PaymentStatus.REJECTED, List.of("Malformed request body")));
  }

  @ExceptionHandler(IdempotencyException.class)
  public ResponseEntity<ErrorResponse> handleIdempotencyConflict(IdempotencyException e) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.getMessage()));
  }

  @ExceptionHandler(AcquiringBankException.class)
  public ResponseEntity<ErrorResponse> handleAcquiringBankError(AcquiringBankException e) {
    log.error("Acquiring bank error", e);
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(new ErrorResponse("Payment could not be processed due to an upstream error. Please retry later."));
  }
}
