package com.checkout.payment.gateway.client.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.CardPayment;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import java.net.SocketTimeoutException;
import java.time.YearMonth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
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

    BankAuthorizationResult result = client.authorize(cardPayment());

    assertThat(result.isAuthorized()).isTrue();
    assertThat(result.getAuthorizationCode()).isEqualTo("abc");
    server.verify();
  }

  @Test
  public void returnsDeclinedWhenBankDoesNotAuthorize() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{\"authorized\":false,\"authorization_code\":\"\"}",
            MediaType.APPLICATION_JSON));

    BankAuthorizationResult result = client.authorize(cardPayment());

    assertThat(result.isAuthorized()).isFalse();
    assertThat(result.getAuthorizationCode()).isNull();
  }

  @Test
  public void throwsWhenBankIsUnavailable() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThatThrownBy(() -> client.authorize(cardPayment()))
        .isInstanceOf(AcquiringBankException.class);
  }

  @Test
  public void throwsWhenBankRejectsRequest() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withBadRequest());

    assertThatThrownBy(() -> client.authorize(cardPayment()))
        .isInstanceOf(AcquiringBankException.class);
  }

  @Test
  public void throwsWhenBankTimesOut() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(request -> { throw new SocketTimeoutException("Read timed out"); });

    assertThatThrownBy(() -> client.authorize(cardPayment()))
        .isInstanceOf(AcquiringBankException.class);
  }

  @Test
  public void throwsWhenResponseIsMissingAuthorizedFlag() {
    server.expect(requestTo(BANK_URL + "/payments"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.authorize(cardPayment()))
        .isInstanceOf(AcquiringBankException.class);
  }

  private static CardPayment cardPayment() {
    return CardPayment.builder()
        .cardNumber("2222405343248877")
        .expiryDate(YearMonth.of(2030, 4))
        .currency("GBP")
        .amount(100)
        .cvv("123")
        .build();
  }

}
