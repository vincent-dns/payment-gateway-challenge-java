package com.checkout.payment.gateway.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentExpiryTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private AcquiringBankClient bank;

  @MockBean
  private Clock clock;

  @BeforeEach
  void fixClockInDecember() {
    when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    when(clock.instant()).thenReturn(Instant.parse("2026-12-01T00:00:00Z"));
  }

  @Test
  void rejectsCurrentMonthBeforeCallingBank() throws Exception {
    submit(12, 2026)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value("Card expiry date must be in the future"));
    verifyNoInteractions(bank);
  }

  @Test
  void acceptsJanuaryOfNextYear() throws Exception {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));
    submit(1, 2027)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Authorized"));
  }

  private ResultActions submit(int month, int year) throws Exception {
    return mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
        .content("""
            {"card_number":"2222405343248877","expiry_month":%d,"expiry_year":%d,\
             "currency":"GBP","cvv":"123","amount":100}\
            """.formatted(month, year)));
  }
}
