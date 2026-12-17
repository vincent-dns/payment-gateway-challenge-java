package com.checkout.payment.gateway.controller;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentAmountTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private AcquiringBankClient bank;

  @ParameterizedTest
  @ValueSource(strings = {"100.99", "100.0", "1e2", "\"100\"", "true", "null", "0", "-1",
      "9223372036854775808"})
  void rejectsInvalidAmountsBeforeCallingBank(String amount) throws Exception {
    submit(amount)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"));
    verifyNoInteractions(bank);
  }

  @Test
  void sendsIntegerMinorUnitsUnchanged() throws Exception {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));

    submit("1050")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.amount").value(1050));
    verify(bank).authorize(argThat(request -> request.getAmount() == 1050L));
  }

  private ResultActions submit(String amount) throws Exception {
    return mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
        .content("""
            {"card_number":"2222405343248877","expiry_month":12,"expiry_year":2099,\
             "currency":"GBP","cvv":"123","amount":%s}\
            """.formatted(amount)));
  }
}
