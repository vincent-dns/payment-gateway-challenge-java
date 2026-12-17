package com.checkout.payment.gateway.client.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.YearMonth;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

public class SimulatorBankClientTest {

  private static final String BANK_URL = "http://bank.test";

  private MockRestServiceServer server;

  private SimulatorBankClient client;

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    client = new SimulatorBankClient(restTemplate, BANK_URL);
  }

  @AfterEach
  void verifyBankRequests() {
    server.verify();
  }

  @Test
  void treatsRateLimitingAsUnavailableWithoutExposingTheBankBody() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("internal bank details"));

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.UNAVAILABLE))
        .hasCauseInstanceOf(HttpClientErrorException.TooManyRequests.class)
        .hasMessageContaining("429")
        .hasMessageNotContaining("internal bank details");
  }

  @ParameterizedTest
  @EnumSource(value = HttpStatus.class, names = {"CREATED", "ACCEPTED", "PARTIAL_CONTENT"})
  void rejectsNon200SuccessEvenWhenBodyLooksLikeAnApproval(HttpStatus status) {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withStatus(status)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"authorized\":true,\"authorization_code\":\"abc\"}"));

    assertInvalidResponse();
  }

  @Test
  void rejectsRedirectEvenWhenBodyLooksLikeAnApproval() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withStatus(HttpStatus.TEMPORARY_REDIRECT)
            .header("Location", BANK_URL + "/other")
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"authorized\":true,\"authorization_code\":\"abc\"}"));

    assertInvalidResponse();
  }

  @Test
  void rejectsNoContentInsteadOfInferringADecline() {
    server.expect(requestTo(BANK_URL + "/payments")).andRespond(withNoContent());

    assertInvalidResponse();
  }

  @Test
  void rejectsUnexpectedResponseMediaType() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("<html>Maintenance</html>", MediaType.TEXT_HTML));

    assertInvalidResponse();
  }

  @Test
  void discardsAuthorizationCodeOnExplicitDecline() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":false,\"authorization_code\":\"stale\"}",
            MediaType.APPLICATION_JSON));

    assertThat(client.authorize(authorizationRequest()))
        .isEqualTo(BankAuthorizationResult.declined());
  }

  @Test
  void recognizesReadTimeoutWrappedInAnIoFailure() {
    var timeout = new SocketTimeoutException("Read timed out");
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(request -> {
          throw new IOException("Response interrupted", timeout);
        });

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.READ_TIMEOUT))
        .hasRootCause(timeout);
  }

  @Test
  public void returnsApprovedWhenBankAuthorizes() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.card_number").value("2222405343248877"))
        .andExpect(jsonPath("$.expiry_date").value("04/2030"))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(100))
        .andExpect(jsonPath("$.cvv").value("123"))
        .andRespond(withSuccess("{\"authorized\":true,\"authorization_code\":\"abc\"}",
            MediaType.APPLICATION_JSON));

    BankAuthorizationResult result = client.authorize(authorizationRequest());

    assertThat(result.isAuthorized()).isTrue();
    assertThat(result.getAuthorizationCode()).isEqualTo("abc");
  }

  @Test
  public void returnsDeclinedWhenBankDoesNotAuthorize() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":false,\"authorization_code\":\"\"}",
            MediaType.APPLICATION_JSON));

    BankAuthorizationResult result = client.authorize(authorizationRequest());

    assertThat(result.isAuthorized()).isFalse();
    assertThat(result.getAuthorizationCode()).isNull();
  }

  @Test
  public void throwsWhenBankIsUnavailable() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.UNAVAILABLE));
  }

  @Test
  public void throwsWhenBankRejectsRequest() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withBadRequest());

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.INVALID_REQUEST));
  }

  @Test
  public void throwsWhenBankTimesOut() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(request -> {
          throw new SocketTimeoutException("Read timed out");
        });

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.READ_TIMEOUT));
  }

  @Test
  public void throwsWhenResponseIsMissingAuthorizedFlag() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertInvalidResponse();
  }

  @Test
  void rejectsApprovalWithoutAuthorizationCode() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":true}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOf(AcquiringBankException.class)
        .hasCauseInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void classifiesTransportExceptionsAndPreservesCauses() {
    assertTransportFailure(new ConnectTimeoutException("connect"), BankErrorType.CONNECT_TIMEOUT);
    assertTransportFailure(new ConnectionRequestTimeoutException("pool"),
        BankErrorType.CONNECTION_POOL_TIMEOUT);
    assertTransportFailure(new ConnectException("refused"), BankErrorType.COMMUNICATION_ERROR);
  }

  private void assertTransportFailure(IOException cause, BankErrorType expected) {
    server.reset();
    server.expect(requestTo(BANK_URL + "/payments")).andRespond(request -> {
      throw cause;
    });
    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(expected))
        .hasRootCause(cause);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "", "{", "{\"authorized\":null}", "{\"authorized\":{}}",
      "{\"authorized\":true,\"authorization_code\":null}",
      "{\"authorized\":true,\"authorization_code\":\"\"}",
      "{\"authorized\":true,\"authorization_code\":\" \"}"
  })
  void rejectsInvalidResponses(String body) {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    assertInvalidResponse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"1", "0", "-1", "1.0", "\"true\"", "\"false\"", "[true]"})
  void rejectsNonBooleanDecisions(String decision) {
    String body = "{\"authorized\":%s,\"authorization_code\":\"abc\"}".formatted(decision);
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertInvalidResponse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"123", "1.5", "true", "false", "{}", "[]"})
  void rejectsNonStringAuthorizationCodes(String code) {
    String body = "{\"authorized\":true,\"authorization_code\":%s}".formatted(code);
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertInvalidResponse();
  }

  @Test
  void preservesLeadingZerosInStringAuthorizationCode() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":true,\"authorization_code\":\"00123\"}",
            MediaType.APPLICATION_JSON));

    assertThat(client.authorize(authorizationRequest()).getAuthorizationCode()).isEqualTo("00123");
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"authorized\":false}",
      "{\"authorized\":false,\"authorization_code\":null}"})
  void acceptsDeclinesWithoutACode(String body) {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertThat(client.authorize(authorizationRequest()))
        .isEqualTo(BankAuthorizationResult.declined());
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "{\"authorized\":false,\"authorized\":true,\"authorization_code\":\"abc\"}",
      "{\"authorized\":false,\"authorized\":false}",
      "{\"authorized\":true,\"authorization_code\":\"abc\",\"authorization_code\":\"xyz\"}",
      "{\"authorized\":false,\"metadata\":{\"id\":1,\"id\":2}}"
  })
  void rejectsDuplicateFields(String body) {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertInvalidResponse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"authorized\":false}", "[]", "true", "null",
      "42", "\"extra\"", "garbage"})
  void rejectsContentAfterAnApproval(String suffix) {
    String body = "{\"authorized\":true,\"authorization_code\":\"abc\"}\n" + suffix;
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

    assertInvalidResponse();
  }

  @Test
  void acceptsWhitespaceAfterASingleDecision() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":false} \r\n\t", MediaType.APPLICATION_JSON));

    assertThat(client.authorize(authorizationRequest()))
        .isEqualTo(BankAuthorizationResult.declined());
  }

  private void assertInvalidResponse() {
    assertThatThrownBy(() -> client.authorize(authorizationRequest()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(BankErrorType.INVALID_RESPONSE));
  }

  private static BankAuthorizationRequest authorizationRequest() {
    return BankAuthorizationRequest.builder()
        .cardNumber("2222405343248877")
        .expiryDate(YearMonth.of(2030, 4))
        .currency("GBP")
        .amount(100)
        .cvv("123")
        .build();
  }

}
