package com.checkout.payment.gateway.client.simulator;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import java.net.SocketTimeoutException;
import java.net.URI;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.core5.http.ConnectionRequestTimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Adapts card authorizations to the simulator's payments endpoint.
 * Only HTTP 200 can carry a final approval or decline.
 */
@Component
public final class SimulatorBankClient implements AcquiringBankClient {

  private final RestTemplate restTemplate;

  private final URI paymentsUri;

  public SimulatorBankClient(RestTemplate restTemplate, @Value("${bank.url}") String bankUrl) {
    this.restTemplate = restTemplate;
    this.paymentsUri = UriComponentsBuilder.fromUriString(bankUrl).pathSegment("payments")
        .build().toUri();
  }

  /**
   * Submits one authorization without retrying an uncertain outcome.
   *
   * @param payment validated card details and amount
   * @return the bank's approval with its code, or an explicit decline
   * @throws AcquiringBankException if the bank call fails or its response is incomplete
   */
  @Override
  public BankAuthorizationResult authorize(BankAuthorizationRequest payment) {
    try {
      var response = restTemplate.postForEntity(paymentsUri, SimulatorBankRequest.from(payment),
          SimulatorBankResponse.class);
      if (!HttpStatus.OK.equals(response.getStatusCode())) {
        throw new AcquiringBankException(BankErrorType.INVALID_RESPONSE, "Unexpected bank status");
      }
      return toResult(response.getBody());
    } catch (HttpStatusCodeException e) {
      var status = e.getStatusCode();
      BankErrorType type = status.is5xxServerError() || status.value() == 429
          ? BankErrorType.UNAVAILABLE : BankErrorType.INVALID_REQUEST;
      throw new AcquiringBankException(type, "Bank returned HTTP " + status.value(), e);
    } catch (RestClientException e) {
      throw new AcquiringBankException(classifyFailure(e), "Bank authorization failed", e);
    }
  }

  /** Response decoding can wrap a socket timeout after the headers have arrived. */
  private static BankErrorType classifyFailure(RestClientException failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConnectionRequestTimeoutException) {
        return BankErrorType.CONNECTION_POOL_TIMEOUT;
      }
      // Apache's connect timeout is a subclass of SocketTimeoutException.
      if (cause instanceof ConnectTimeoutException) {
        return BankErrorType.CONNECT_TIMEOUT;
      }
      if (cause instanceof SocketTimeoutException) {
        return BankErrorType.READ_TIMEOUT;
      }
    }
    return failure instanceof ResourceAccessException
        ? BankErrorType.COMMUNICATION_ERROR : BankErrorType.INVALID_RESPONSE;
  }

  private static BankAuthorizationResult toResult(SimulatorBankResponse response) {
    if (response == null) {
      throw new AcquiringBankException(BankErrorType.INVALID_RESPONSE, "Missing bank decision");
    }
    if (!response.isAuthorized()) {
      return BankAuthorizationResult.declined();
    }
    try {
      return BankAuthorizationResult.approved(response.getAuthorizationCode());
    } catch (IllegalArgumentException e) {
      throw new AcquiringBankException(BankErrorType.INVALID_RESPONSE,
          "Bank approved payment without a valid authorization code", e);
    }
  }
}
