package com.checkout.payment.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.domain.Payment;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "gateway.merchant-id=controller-merchant")
@AutoConfigureMockMvc
class PaymentControllerTest {

  private static final String PAYMENTS = "/api/v1/payments";

  @Autowired
  private MockMvc mvc;

  @Autowired
  private PaymentRepository repository;

  @Autowired
  private ObjectMapper mapper;

  @MockBean
  private AcquiringBankClient bank;

  private void storePayment(UUID id, String merchantId, PaymentStatus decision) {
    repository.add(Payment.builder()
        .id(id)
        .merchantId(merchantId)
        .status(decision)
        .cardNumberLastFour("0042")
        .expiryMonth(7)
        .expiryYear(2024)
        .currency("USD")
        .amount(10)
        .merchantReference("order-42")
        .createdAt(Instant.parse("2023-01-01T00:00:00Z"))
        .build());
  }

  @ParameterizedTest
  @CsvSource({"AUTHORIZED, Authorized", "DECLINED, Declined"})
  void returnsStoredPaymentWithoutCallingBank(PaymentStatus decision, String expectedStatus)
      throws Exception {
    UUID id = UUID.randomUUID();
    storePayment(id, "controller-merchant", decision);

    mvc.perform(get(PAYMENTS + "/{id}", id))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(content().json("""
            {"id":"%s","status":"%s","card_number_last_four":"0042",\
             "expiry_month":7,"expiry_year":2024,"currency":"USD","amount":10,\
             "reference":"order-42"}\
            """.formatted(id, expectedStatus), true));
    verifyNoInteractions(bank);
  }

  @Test
  void otherMerchantsPaymentIsIndistinguishableFromAnUnknownPayment() throws Exception {
    UUID id = UUID.randomUUID();
    var missing = mvc.perform(get(PAYMENTS + "/{id}", id))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("payment_not_found"))
        .andExpect(jsonPath("$.message").value("Payment with id " + id + " was not found"))
        .andReturn().getResponse().getContentAsString();

    storePayment(id, "other-merchant", PaymentStatus.AUTHORIZED);
    mvc.perform(get(PAYMENTS + "/{id}", id).header("X-Merchant-Id", "other-merchant"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(content().string(missing));
    verifyNoInteractions(bank);
  }

  @Test
  void rejectsUnparseablePaymentId() throws Exception {
    mvc.perform(get(PAYMENTS + "/{id}", "not-a-uuid"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("invalid_payment_id"))
        .andExpect(jsonPath("$.message").value("Payment id must be a valid UUID"));
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @CsvSource({"0001, Authorized", "0002, Declined"})
  void createsPaymentWithOnlyPublicFields(String suffix, String decision) throws Exception {
    when(bank.authorize(any())).thenReturn(decision.equals("Authorized")
        ? BankAuthorizationResult.approved("private-bank-code")
            : BankAuthorizationResult.declined());

    var result = mvc.perform(post(PAYMENTS).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"card_number":"222240534324%s","expiry_month":12,"expiry_year":2099,\
                 "currency":"GBP","amount":1050,"cvv":"012"}\
                """.formatted(suffix)))
        .andExpect(status().isCreated())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(header().exists(HttpHeaders.LOCATION))
        .andReturn();

    UUID id = UUID.fromString(mapper.readTree(result.getResponse().getContentAsString())
        .required("id").asText());
    assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
        .isEqualTo(PAYMENTS + "/" + id);
    content().json("""
        {"id":"%s","status":"%s","card_number_last_four":"%s",\
         "expiry_month":12,"expiry_year":2099,"currency":"GBP","amount":1050}\
        """.formatted(id, decision, suffix), true).match(result);
    assertThat(repository.get(id)).hasValueSatisfying(payment ->
        assertThat(payment.getMerchantId()).isEqualTo("controller-merchant"));
    verify(bank).authorize(any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"card_number", "expiry_month", "expiry_year",
      "currency", "amount", "cvv"})
  void rejectsMissingRequiredFieldBeforeAuthorization(String field) throws Exception {
    var request = mapper.createObjectNode()
        .put("card_number", "2222405343240001")
        .put("expiry_month", 12)
        .put("expiry_year", 2099)
        .put("currency", "GBP")
        .put("amount", 1050)
        .put("cvv", "012");
    request.remove(field);

    mvc.perform(post(PAYMENTS).contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(request)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors").isNotEmpty())
        .andExpect(jsonPath("$.id").doesNotExist())
        .andExpect(header().doesNotExist(HttpHeaders.LOCATION));
    verifyNoInteractions(bank);
  }
}
