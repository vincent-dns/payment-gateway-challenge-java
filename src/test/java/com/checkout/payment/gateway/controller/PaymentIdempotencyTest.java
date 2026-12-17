package com.checkout.payment.gateway.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "idempotency.max-entries=1")
@AutoConfigureMockMvc
@DirtiesContext
class PaymentIdempotencyTest {

  @Autowired
  private MockMvc mvc;

  @Autowired
  private ObjectMapper mapper;

  @MockBean
  private AcquiringBankClient bank;

  private MockHttpServletRequestBuilder payment(String key, int amount) {
    return post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", key)
        .content("""
            {"card_number":"2222405343248877","expiry_month":12,"expiry_year":2099,\
             "currency":"GBP","cvv":"123","amount":%d}\
            """.formatted(amount));
  }

  @Test
  void rejectsInvalidAndRepeatedHeadersBeforeCallingBank() throws Exception {
    mvc.perform(payment("1-2-3-4-5", 1050)).andExpect(status().isBadRequest());
    String key = UUID.randomUUID().toString();
    mvc.perform(payment(key, 1050).header("Idempotency-Key", key))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(bank);
  }

  @Test
  void fullStoreStillReplaysOriginalPaymentAndDetectsConflicts() throws Exception {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));
    String key = UUID.randomUUID().toString();
    var first = mvc.perform(payment(key, 1050)).andExpect(status().isCreated());
    String body = first.andReturn().getResponse().getContentAsString();
    UUID paymentId = UUID.fromString(mapper.readTree(body).required("id").asText());
    String expectedLocation = "http://localhost/api/v1/payments/" + paymentId;
    first.andExpect(header().string(HttpHeaders.LOCATION, expectedLocation));
    mvc.perform(payment(UUID.randomUUID().toString(), 1050))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("idempotency_capacity_exceeded"));
    mvc.perform(payment(key, 2000)).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("idempotency_key_conflict"));
    mvc.perform(payment(key, 1050)).andExpect(status().isCreated())
        .andExpect(header().string(HttpHeaders.LOCATION, expectedLocation))
        .andExpect(content().json(body, true));
    verify(bank).authorize(any());
  }
}
