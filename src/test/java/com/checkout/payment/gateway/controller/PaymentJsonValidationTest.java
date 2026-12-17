package com.checkout.payment.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentJsonValidationTest {

  @Autowired
  private MockMvc mvc;

  @Autowired
  private ObjectMapper mapper;

  @MockBean
  private AcquiringBankClient bank;

  @ParameterizedTest
  @ValueSource(strings = {"expiry_mnth", "discount", "Amount", "merchant_id"})
  void reportsOnlyTheFirstUnknownField(String field) throws Exception {
    var json = mapper.readValue(validBody(), ObjectNode.class);
    json.put(field, "private-value").putNull("another_field");
    assertUnknownField(json, "Unknown field: " + field);
  }

  @Test
  void reportsUnknownFieldsWithNullOrObjectValues() throws Exception {
    var json = mapper.readValue(validBody(), ObjectNode.class);
    String field = "a".repeat(64);
    json.putNull(field);
    assertUnknownField(json, "Unknown field: " + field);
    json.putObject(field).put("nested", "private-value");
    assertUnknownField(json, "Unknown field: " + field);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "2222405343240001", "123", "card_123", "a\nb", "a\rb", "a.b",
      "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijklm"})
  void hidesUnsafeUnknownFieldNames(String field) throws Exception {
    var json = mapper.readValue(validBody(), ObjectNode.class);
    json.put(field, "private-value");
    assertUnknownField(json, "Unknown field in payment request");
  }

  private void assertUnknownField(ObjectNode json, String message) throws Exception {
    var response = mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(json)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value(message))
        .andExpect(jsonPath("$.errors.length()").value(1))
        .andReturn().getResponse();
    assertThat(response.getContentAsString()).doesNotContain("private-value");
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @CsvSource({"12.9,2099", "12.0,2099", "1e1,2099", "12,2099.7", "12,2099.0", "12,2.099e3"})
  void rejectsFloatingPointExpiryFields(String month, String year) throws Exception {
    assertRejected(month, year, "");
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "\"amount\":200", "\"amount\":100", "\"expiry_month\":11", "\"expiry_year\":2098",
      "\"card_number\":\"2222405343248879\"", "\"cvv\":\"456\"", "\"currency\":\"USD\"",
      "\"reference\":\"first\",\"reference\":\"second\""
  })
  void rejectsRepeatedFieldsEvenWhenBothValuesAreValid(String fields) throws Exception {
    assertRejected("12", "2099", ", " + fields);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "[]", "null", "true", "42", "\"extra\"", "garbage"})
  void rejectsTrailingContent(String suffix) throws Exception {
    assertRejected(validBody() + suffix);
  }

  @ParameterizedTest
  @ValueSource(strings = {"card_number", "cvv"})
  void rejectsNumericCardDetails(String field) throws Exception {
    var json = mapper.readValue(validBody(), ObjectNode.class);
    json.put(field, json.get(field).asLong());
    assertRejected(json.toString());
  }

  @ParameterizedTest
  @CsvSource({
      "card_number, ''", "card_number, ' '", "card_number, 1234567890123",
      "card_number, 12345678901234567890", "card_number, 1234567890123a",
      "cvv, ''", "cvv, ' '", "cvv, 12", "cvv, 12345", "cvv, 12a",
      "currency, ''", "currency, ' '", "currency, gbp", "currency, XYZ"
  })
  void rejectsInvalidCardDetailsAndCurrenciesBeforeAuthorization(String field, String value)
      throws Exception {
    var json = mapper.readValue(validBody(), ObjectNode.class);
    json.put(field, value);
    assertRejected(json.toString());
  }

  @Test
  void rejectsFiveDigitExpiryYearBeforeAuthorization() throws Exception {
    assertRejected("12", "10000", "");
  }

  @Test
  void rejectsStringExpiryFields() throws Exception {
    assertRejected("\"12\"", "2099", "");
    assertRejected("12", "\"2099\"", "");
  }

  @Test
  void omitsCardNumberAndCvvWhenSerializingPaymentRequest() throws Exception {
    var request = mapper.readValue(validBody(), PaymentRequest.class);
    var output = mapper.readTree(mapper.writeValueAsBytes(request));
    assertThat(output.has("card_number")).isFalse();
    assertThat(output.has("cardNumber")).isFalse();
    assertThat(output.has("cvv")).isFalse();
    assertThat(output.path("amount").asInt()).isEqualTo(100);
  }

  @Test
  void preservesCardStringsAndAllowsTrailingWhitespace() throws Exception {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));
    mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
            .content(validBody().replace("2222405343248877", "0022405343248877")
                .replace("123", "012") + " \r\n\t"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.card_number").doesNotExist())
        .andExpect(jsonPath("$.cvv").doesNotExist());
    verify(bank).authorize(argThat(r -> r.getCardNumber().equals("0022405343248877")
        && r.getCvv().equals("012")));
  }

  private String validBody() {
    return body("12", "2099", "");
  }

  private String body(String month, String year, String extraFields) {
    return """
        {"card_number":"2222405343248877","expiry_month":%s,"expiry_year":%s,\
         "currency":"GBP","cvv":"123","amount":100%s}\
        """.formatted(month, year, extraFields);
  }

  private void assertRejected(String month, String year, String extraFields) throws Exception {
    assertRejected(body(month, year, extraFields));
  }

  private void assertRejected(String body) throws Exception {
    mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"));
    verifyNoInteractions(bank);
  }
}
