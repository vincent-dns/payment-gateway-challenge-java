package com.checkout.payment.gateway.client.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.client.BankAuthorizationRequest;
import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.YearMonth;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.client.RestTemplate;

@SpringBootTest(properties = "bank.http.read-timeout=300ms")
@Timeout(5)
class BankHttpClientTest {

  @Autowired
  private RestTemplate restTemplate;

  private HttpServer server;
  private SimulatorBankClient client;
  private final AtomicInteger requests = new AtomicInteger();

  @BeforeEach
  void startBank() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    client = new SimulatorBankClient(restTemplate,
        "http://127.0.0.1:" + server.getAddress().getPort() + "/");
  }

  @AfterEach
  void stopBank() {
    server.stop(0);
  }

  @Test
  void timesOutWhenBankDoesNotRespond() {
    server.createContext("/payments", exchange -> {
      requests.incrementAndGet();
      exchange.getRequestBody().readAllBytes();
      // Leave the exchange open until the client's read timeout expires.
    });
    assertSingleAttempt(BankErrorType.READ_TIMEOUT);
  }

  @Test
  void doesNotRetryServiceUnavailable() {
    server.createContext("/payments", exchange -> {
      requests.incrementAndGet();
      exchange.getRequestBody().readAllBytes();
      exchange.getResponseHeaders().add("Retry-After", "0");
      exchange.sendResponseHeaders(503, -1);
      exchange.close();
    });
    assertSingleAttempt(BankErrorType.UNAVAILABLE);
  }

  private void assertSingleAttempt(BankErrorType expected) {
    server.start();
    var request = BankAuthorizationRequest.builder()
        .cardNumber("2222405343248877").expiryDate(YearMonth.of(2030, 4))
        .currency("GBP").amount(100).cvv("123").build();
    assertThatThrownBy(() -> client.authorize(request))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(expected));
    assertThat(requests.get()).isOne();
  }
}
