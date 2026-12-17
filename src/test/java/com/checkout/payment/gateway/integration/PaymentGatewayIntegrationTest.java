package com.checkout.payment.gateway.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Exercises both HTTP boundaries with a local bank and the real gateway components. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "server.address=127.0.0.1")
@DirtiesContext
@Execution(ExecutionMode.SAME_THREAD)
class PaymentGatewayIntegrationTest {

  private static final String PAYMENTS = "/api/v1/payments";
  private static final String APPROVED_SUFFIX = "0001";
  private static HttpServer bank;

  @Autowired
  private TestRestTemplate gateway;

  @Autowired
  private ObjectMapper mapper;

  private final Queue<JsonNode> requests = new ConcurrentLinkedQueue<>();
  private final String key = UUID.randomUUID().toString();

  @DynamicPropertySource
  static void startBank(DynamicPropertyRegistry registry) throws IOException {
    bank = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    bank.start();
    registry.add("bank.url", () -> "http://localhost:" + bank.getAddress().getPort());
  }

  @AfterAll
  static void stopBank() {
    bank.stop(0);
  }

  @AfterEach
  void removeBankHandler() {
    bank.removeContext("/");
  }

  private void bankResponds(int status, String body) {
    bank.createContext("/", exchange -> {
      try (exchange) {
        requests.add(mapper.readTree(exchange.getRequestBody()));
        if (!"POST".equals(exchange.getRequestMethod())
            || !"/payments".equals(exchange.getRequestURI().toString())) {
          exchange.sendResponseHeaders(404, -1);
          return;
        }
        exchange.getResponseHeaders()
            .set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
      }
    });
  }

  private ObjectNode payment(String suffix) {
    return payment(suffix, 1050);
  }

  private ObjectNode payment(String suffix, int amount) {
    return mapper.createObjectNode()
        .put("card_number", "222240534324" + suffix)
        .put("expiry_month", 4)
        .put("expiry_year", 2099)
        .put("currency", "GBP")
        .put("amount", amount)
        .put("cvv", "012");
  }

  private ResponseEntity<JsonNode> submit(ObjectNode payment) {
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.set("Idempotency-Key", key);
    return gateway.postForEntity(PAYMENTS, new HttpEntity<>(payment, headers), JsonNode.class);
  }

  @ParameterizedTest
  @CsvSource({"0001, Authorized", "0002, Declined"})
  void storesAndReplaysBankDecisionWithoutAnotherAuthorization(String suffix, String decision) {
    bankResponds(200, "Authorized".equals(decision)
        ? "{\"authorized\":true,\"authorization_code\":\"private-code\"}"
        : "{\"authorized\":false,\"authorization_code\":\"\"}");

    var created = submit(payment(suffix));
    assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    var location = Objects.requireNonNull(created.getHeaders().getLocation());
    var id = UUID.fromString(Objects.requireNonNull(created.getBody()).required("id").asText());
    assertThat(location.toString()).isEqualTo(PAYMENTS + "/" + id);
    var expected = mapper.createObjectNode()
        .put("id", id.toString()).put("status", decision).put("card_number_last_four", suffix)
        .put("expiry_month", 4).put("expiry_year", 2099).put("currency", "GBP").put("amount", 1050);
    assertThat(created.getBody()).isEqualTo(expected);

    var replay = submit(payment(suffix));
    assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(replay.getHeaders().getLocation()).isEqualTo(location);
    assertThat(replay.getBody()).isEqualTo(expected);

    URI creationUri = URI.create(gateway.getRootUri() + PAYMENTS);
    var lookup = gateway.getForEntity(creationUri.resolve(location), JsonNode.class);
    assertThat(lookup.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(lookup.getBody()).isEqualTo(expected);
    assertThat(requests).containsExactly(mapper.createObjectNode()
        .put("card_number", "222240534324" + suffix).put("expiry_date", "04/2099")
        .put("currency", "GBP").put("amount", 1050).put("cvv", "012"));
  }

  @Test
  void rejectionLeavesKeyAvailableAndChangedAmountConflictsAfterApproval() {
    bankResponds(200, "{\"authorized\":true,\"authorization_code\":\"abc\"}");
    var rejected = submit(payment(APPROVED_SUFFIX, 0));
    assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(Objects.requireNonNull(rejected.getBody()).required("status").asText())
        .isEqualTo("Rejected");
    assertThat(rejected.getHeaders().getLocation()).isNull();
    assertThat(requests).isEmpty();

    assertThat(submit(payment(APPROVED_SUFFIX)).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    var conflict = submit(payment(APPROVED_SUFFIX, 1051));
    assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(Objects.requireNonNull(conflict.getBody()).required("code").asText())
        .isEqualTo("idempotency_key_conflict");
    assertThat(requests).hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({"503, 503", "200, 502"})
  void replaysUnavailableOrMalformedBankResponseWithoutResubmission(int bankStatus, int status) {
    bankResponds(bankStatus, bankStatus == 503 ? "{}" : "{\"authorized\":1}");
    for (int attempt = 0; attempt < 2; attempt++) {
      var result = submit(payment("0000"));
      assertThat(result.getStatusCode().value()).isEqualTo(status);
      assertThat(result.getHeaders().getLocation()).isNull();
      assertThat(Objects.requireNonNull(result.getBody()).path("code").asText())
          .isEqualTo("acquiring_bank_unavailable");
    }
    assertThat(requests).hasSize(1);
  }

  @Test
  void unsupportedResponseTypeDoesNotAuthorizeOrReserveTheKey() {
    bankResponds(200, "{\"authorized\":true,\"authorization_code\":\"abc\"}");
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_XML_VALUE);
    headers.set("Idempotency-Key", key);
    var response = gateway.postForEntity(PAYMENTS,
        new HttpEntity<>(payment(APPROVED_SUFFIX), headers), String.class);
    assertThat(response).extracting(ResponseEntity::getStatusCode, ResponseEntity::getBody)
        .containsExactly(HttpStatus.NOT_ACCEPTABLE, null);
    assertThat(requests).isEmpty();

    // A changed amount would conflict if the rejected request had reserved the key.
    assertThat(submit(payment(APPROVED_SUFFIX, 1051)).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(requests).hasSize(1);
  }

  @Test
  void unknownPaymentReturnsNotFoundWithoutContactingBank() {
    bankResponds(503, "{}");
    var result = gateway.getForEntity(PAYMENTS + "/" + UUID.randomUUID(), JsonNode.class);
    assertThat(result.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(Objects.requireNonNull(result.getBody()).path("code").asText())
        .isEqualTo("payment_not_found");
    assertThat(requests).isEmpty();
  }
}
