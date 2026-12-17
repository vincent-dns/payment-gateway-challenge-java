package com.checkout.payment.gateway.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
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

@SpringBootTest
@AutoConfigureMockMvc
class PaymentMediaTypeTest {

  private static final String PATH = "/api/v1/payments";
  private static final String PAYMENT = """
      {"card_number":"2222405343248877","expiry_month":12,"expiry_year":2099,
       "currency":"GBP","cvv":"123","amount":1050}
      """;

  @Autowired
  private MockMvc mvc;

  @MockBean
  private AcquiringBankClient bank;

  @ParameterizedTest
  @CsvSource({"'', POST", "/550e8400-e29b-41d4-a716-446655440000, GET"})
  void unsupportedPutReturnsAllowedMethodForRoute(String suffix, String allowedMethod)
      throws Exception {
    mvc.perform(put(PATH + suffix).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().string(HttpHeaders.ALLOW, allowedMethod))
        .andExpect(jsonPath("$.code").value("invalid_request"));
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @ValueSource(strings = {"application/xml", "text/plain", "application/vnd.example+json",
      "application/json;q=0", "application/json;q=0, */*;q=1",
      "*/*, application/json;q=0", "application/*;q=0, */*", "*/*;q=0"})
  void rejectsUnsupportedResponseBeforeAuthorization(String accept) throws Exception {
    mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).accept(accept).content(PAYMENT))
        .andExpect(status().isNotAcceptable())
        .andExpect(content().string(""));
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @ValueSource(strings = {"application/xml", "text/plain", "application/vnd.example+json"})
  void rejectsNonJsonContentTypeBeforeAuthorization(String contentType) throws Exception {
    mvc.perform(post(PATH).contentType(contentType)
        .accept(MediaType.APPLICATION_JSON).content(PAYMENT))
        .andExpect(status().isUnsupportedMediaType());
    verifyNoInteractions(bank);
  }

  @Test
  void rejectsBodyWithoutContentType() throws Exception {
    mvc.perform(post(PATH).content(PAYMENT)).andExpect(status().isUnsupportedMediaType());
    verifyNoInteractions(bank);
  }

  @Test
  void checksAllAcceptHeaderLinesBeforeParsingPayment() throws Exception {
    mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.ACCEPT, "*/*", "application/json;q=0").content("{"))
        .andExpect(status().isNotAcceptable())
        .andExpect(content().string(""));
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @ValueSource(strings = {"application/xml", "application/json;q=0, application/*"})
  void lookupOnlyProducesJson(String accept) throws Exception {
    mvc.perform(get(PATH + "/{id}", UUID.randomUUID()).accept(accept))
        .andExpect(status().isNotAcceptable())
        .andExpect(content().string(""));
  }

  @ParameterizedTest
  @ValueSource(strings = {"application/json", "*/*", "application/xml, application/json",
      "application/*;q=0, application/json;q=0.2", "*/*;q=0, application/*;q=0.5",
      "application/xml;q=0, */*"})
  void returnsJsonWhenAccepted(String accept) throws Exception {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));
    mvc.perform(post(PATH).contentType("application/json;charset=UTF-8")
        .accept(accept).content(PAYMENT))
        .andExpect(status().isCreated())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    verify(bank).authorize(any());
  }
}
