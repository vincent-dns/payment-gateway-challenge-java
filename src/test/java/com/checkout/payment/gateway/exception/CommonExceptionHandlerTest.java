package com.checkout.payment.gateway.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorCode;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.RejectedResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

public class CommonExceptionHandlerTest {

  private final MeterRegistry registry = new SimpleMeterRegistry();

  private final CommonExceptionHandler handler =
      new CommonExceptionHandler(new PaymentMetrics(registry));

  @Test
  void preservesAllSupportedMethodsInAllowHeader() {
    var exception = new HttpRequestMethodNotSupportedException("PUT", List.of("GET", "POST"));

    var response = handler.handleUnexpected(exception);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    assertThat(response.getHeaders().getAllow())
        .containsExactlyInAnyOrder(HttpMethod.GET, HttpMethod.POST);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
  }

  @Test
  void paymentNotFoundReturns404WithErrorCode() {
    UUID id = UUID.randomUUID();

    ResponseEntity<ErrorResponse> response =
        handler.handleNotFound(new PaymentNotFoundException(id));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.PAYMENT_NOT_FOUND);
    assertThat(response.getBody().getMessage()).contains(id.toString());
  }

  @Test
  void validationFailureReturns400RejectedWithAllErrorsAndRecordsMetric() throws Exception {
    BeanPropertyBindingResult bindingResult =
        new BeanPropertyBindingResult(new Object(), "paymentRequest");
    bindingResult.addError(new FieldError("paymentRequest", "cardNumber",
        "card_number must be 14-19 numeric characters"));
    bindingResult.addError(new FieldError("paymentRequest", "currency",
        "currency must be one of USD, GBP, EUR"));
    MethodArgumentNotValidException exception =
        new MethodArgumentNotValidException(dummyParameter(), bindingResult);

    ResponseEntity<RejectedResponse> response = handler.handleValidation(exception);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().getStatus()).isEqualTo(PaymentStatus.REJECTED);
    assertThat(response.getBody().getErrors()).containsExactlyInAnyOrder(
        "card_number must be 14-19 numeric characters",
        "currency must be one of USD, GBP, EUR");
    assertThat(rejectedCount()).isEqualTo(1.0);
  }

  @Test
  void malformedBodyReturns400RejectedAndRecordsMetric() {
    HttpMessageNotReadableException exception =
        new HttpMessageNotReadableException("JSON parse error",
            new MockHttpInputMessage(new byte[0]));

    ResponseEntity<RejectedResponse> response = handler.handleUnreadable(exception);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().getStatus()).isEqualTo(PaymentStatus.REJECTED);
    assertThat(response.getBody().getErrors()).containsExactly("Malformed request body");
    assertThat(rejectedCount()).isEqualTo(1.0);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void countsUnknownFieldOnceWithoutLoggingRequestData(CapturedOutput output) {
    var mapper = new ObjectMapper();
    var cause = assertThrows(UnrecognizedPropertyException.class,
        () -> mapper.readValue("{\"expiry_mnth\":\"private-value\"}", PaymentRequest.class));
    var exception = new HttpMessageNotReadableException("private-value", cause,
        new MockHttpInputMessage(new byte[0]));

    var response = handler.handleUnreadable(exception);

    assertThat(response.getBody().getErrors()).containsExactly("Unknown field: expiry_mnth");
    assertThat(rejectedCount()).isEqualTo(1.0);
    assertThat(output.getAll()).contains("UnrecognizedPropertyException")
        .doesNotContain("expiry_mnth", "private-value");
  }

  @Test
  void invalidPaymentIdReturns400WithErrorCode() throws Exception {
    MethodArgumentTypeMismatchException exception = new MethodArgumentTypeMismatchException(
        "abc", UUID.class, "id", dummyParameter(), new IllegalArgumentException("Invalid UUID"));

    ResponseEntity<ErrorResponse> response = handler.handleTypeMismatch(exception);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.INVALID_PAYMENT_ID);
  }

  @Test
  void idempotencyConflictReturns409WithErrorCode() {
    ResponseEntity<ErrorResponse> response =
        handler.handleIdempotencyConflict(IdempotencyKeyConflictException.payloadMismatch());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_CONFLICT);
  }

  @ParameterizedTest
  @CsvSource({
      "INVALID_REQUEST, BAD_GATEWAY",
      "COMMUNICATION_ERROR, BAD_GATEWAY",
      "INVALID_RESPONSE, BAD_GATEWAY",
      "UNAVAILABLE, SERVICE_UNAVAILABLE",
      "CONNECTION_POOL_TIMEOUT, SERVICE_UNAVAILABLE",
      "CONNECT_TIMEOUT, GATEWAY_TIMEOUT",
      "READ_TIMEOUT, GATEWAY_TIMEOUT"
  })
  void mapsBankFailuresWithoutLeakingInternalDetails(BankErrorType type, HttpStatus expected) {
    var exception = new AcquiringBankException(type,
        "Connection refused to http://bank.internal:8080");

    ResponseEntity<ErrorResponse> response = handler.handleAcquiringBankError(exception);

    assertThat(response.getStatusCode()).isEqualTo(expected);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.ACQUIRING_BANK_UNAVAILABLE);
    assertThat(response.getBody().getMessage())
        .isEqualTo("The payment outcome could not be confirmed.");
    assertThat(rejectedCount()).isZero();
  }

  @Test
  void unexpectedErrorReturns500WithoutLeakingInternalDetails() {
    ResponseEntity<ErrorResponse> response =
        handler.handleUnexpected(
            new IllegalStateException("NullPointer in PaymentService line 42"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody().getCode()).isEqualTo(ErrorCode.INTERNAL_ERROR);
    assertThat(response.getBody().getMessage()).doesNotContain("PaymentService");
  }

  @Test
  void nonRejectionErrorsDoNotRecordRejectedMetric() {
    handler.handleNotFound(new PaymentNotFoundException(UUID.randomUUID()));
    handler.handleUnexpected(new RuntimeException("boom"));

    assertThat(rejectedCount()).isZero();
  }

  private double rejectedCount() {
    return registry.get("payments.processed").tag("outcome", "Rejected").counter().count();
  }

  private static MethodParameter dummyParameter() throws NoSuchMethodException {
    return new MethodParameter(
        CommonExceptionHandlerTest.class.getDeclaredMethod("dummyHandler", Object.class), 0);
  }

  @SuppressWarnings("unused")
  private static void dummyHandler(Object body) {
  }

}
