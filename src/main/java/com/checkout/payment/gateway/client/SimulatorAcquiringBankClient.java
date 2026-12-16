package com.checkout.payment.gateway.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Component
public class SimulatorAcquiringBankClient implements AcquiringBankClient {

  private final RestTemplate restTemplate;

  private final String bankUrl;

  public SimulatorAcquiringBankClient(RestTemplate restTemplate, @Value("${bank.url}") String bankUrl) {
    this.restTemplate = restTemplate;
    this.bankUrl = bankUrl;
  }

  @Override
  public BankPaymentResponse authorize(BankPaymentRequest request) {
    return null;
  }
}
