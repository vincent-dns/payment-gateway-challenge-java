package com.checkout.payment.gateway.client.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

public class SimulatorBankRequestTest {

  private static final String CARD_NUMBER = "2222405343248877";

  private static final String CVV = "987";

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void mapsAllFieldsFromBankAuthorizationRequest() {
    SimulatorBankRequest request =
        SimulatorBankRequest.from(authorizationRequest(YearMonth.of(2030, 4)));

    assertThat(request.getCardNumber()).isEqualTo(CARD_NUMBER);
    assertThat(request.getCurrency()).isEqualTo("GBP");
    assertThat(request.getAmount()).isEqualTo(1050L);
    assertThat(request.getCvv()).isEqualTo(CVV);
  }

  @Test
  void formatsSingleDigitMonthWithLeadingZero() {
    SimulatorBankRequest request =
        SimulatorBankRequest.from(authorizationRequest(YearMonth.of(2030, 4)));

    assertThat(request.getExpiryDate()).isEqualTo("04/2030");
  }

  @Test
  void formatsTwoDigitMonthUnchanged() {
    SimulatorBankRequest request =
        SimulatorBankRequest.from(authorizationRequest(YearMonth.of(2031, 12)));

    assertThat(request.getExpiryDate()).isEqualTo("12/2031");
  }

  @Test
  void serializesToSimulatorJsonContract() throws Exception {
    SimulatorBankRequest request =
        SimulatorBankRequest.from(authorizationRequest(YearMonth.of(2030, 4)));

    JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(request));

    assertThat(json.get("card_number").asText()).isEqualTo(CARD_NUMBER);
    assertThat(json.get("expiry_date").asText()).isEqualTo("04/2030");
    assertThat(json.get("currency").asText()).isEqualTo("GBP");
    assertThat(json.get("amount").asLong()).isEqualTo(1050L);
    assertThat(json.get("cvv").asText()).isEqualTo(CVV);
    assertThat(json.size()).isEqualTo(5);
  }

  @Test
  void toStringMasksCardNumberAndOmitsCvv() {
    SimulatorBankRequest request =
        SimulatorBankRequest.from(authorizationRequest(YearMonth.of(2030, 4)));

    String text = request.toString();

    assertThat(text)
        .doesNotContain(CARD_NUMBER)
        .doesNotContain(CVV)
        .contains("****8877")
        .contains("04/2030")
        .contains("GBP");
  }

  @Test
  void builderHidesSensitiveFields() {
    var builder = SimulatorBankRequest.builder().cardNumber(CARD_NUMBER).cvv(CVV);
    assertThat(builder.toString()).doesNotContain(CARD_NUMBER, CVV);
  }

  private static BankAuthorizationRequest authorizationRequest(YearMonth expiry) {
    return BankAuthorizationRequest.builder()
        .cardNumber(CARD_NUMBER)
        .expiryDate(expiry)
        .currency("GBP")
        .amount(1050)
        .cvv(CVV)
        .build();
  }

}
