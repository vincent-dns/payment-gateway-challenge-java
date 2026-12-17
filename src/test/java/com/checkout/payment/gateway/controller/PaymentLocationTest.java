package com.checkout.payment.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentLocationTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private AcquiringBankClient bank;

  @ParameterizedTest
  @ValueSource(strings = {"Authorized", "Declined"})
  void locationRetrievesTheCreatedPayment(String decision) throws Exception {
    when(bank.authorize(any())).thenReturn(decision.equals("Authorized")
        ? BankAuthorizationResult.approved("abc") : BankAuthorizationResult.declined());

    var created = mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
        .header(HttpHeaders.HOST, "gateway.example")
        .header("Forwarded", "host=proxy.example;proto=https")
        .queryParam("source", "demo")
        .content("""
            {"card_number":"2222405343248877","expiry_month":12,"expiry_year":2099,
             "currency":"GBP","cvv":"123","amount":1050}
            """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value(decision))
        .andReturn().getResponse();

    URI location = URI.create(created.getHeader(HttpHeaders.LOCATION));
    assertThat(location.toString()).startsWith("/api/v1/payments/").doesNotContain("?");
    mvc.perform(get(location))
        .andExpect(status().isOk())
        .andExpect(content().json(created.getContentAsString(), true));
    verify(bank).authorize(any());
  }
}
