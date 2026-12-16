package com.checkout.payment.gateway.client.simulator;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.CardPayment;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Component
public class SimulatorBankClient implements AcquiringBankClient {

  private final RestTemplate restTemplate;

  private final String bankUrl;

  public SimulatorBankClient(RestTemplate restTemplate, @Value("${bank.url}") String bankUrl) {
    this.restTemplate = restTemplate;
    this.bankUrl = bankUrl;
  }

  @Override
  public BankAuthorizationResult authorize(CardPayment payment) {
    SimulatorBankResponse response;
    SimulatorBankRequest bankRequest = SimulatorBankRequest.from(payment);
    try {
      response = restTemplate.postForObject(bankUrl + "/payments", bankRequest, SimulatorBankResponse.class);
    } catch (RestClientException e) {
      log.error("Call to acquiring bank failed for {}", payment, e);
      throw new AcquiringBankException("Acquiring bank is unavailable", e);
    }
    if (response == null || response.getAuthorized() == null) {
      throw new AcquiringBankException("Unexpected response from acquiring bank");
    }
    return response.getAuthorized()
        ? BankAuthorizationResult.approved(response.getAuthorizationCode())
        : BankAuthorizationResult.declined();
  }
}
