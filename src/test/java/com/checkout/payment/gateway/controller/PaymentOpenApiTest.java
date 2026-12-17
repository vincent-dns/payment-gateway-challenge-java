package com.checkout.payment.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentOpenApiTest {

  @Autowired
  private MockMvc mvc;

  @Autowired
  private ObjectMapper mapper;

  private JsonNode document;
  private JsonNode creation;
  private JsonNode lookup;

  @BeforeEach
  void readGeneratedContract() throws Exception {
    var result = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
    document = mapper.readTree(result.getResponse().getContentAsByteArray());
    var paths = document.required("paths");
    creation = paths.required("/api/v1/payments").required("post");
    lookup = paths.required("/api/v1/payments/{id}").required("get");
  }

  @Test
  void creationUsesCreatedInsteadOfOkAndRequiresLocation() {
    var responses = creation.required("responses");
    assertThat(responses.has("200")).isFalse();
    var location = responses.at("/201/headers/Location");
    assertThat(location.path("required").asBoolean()).isTrue();
    assertThat(location.at("/schema/format").asText()).isEqualTo("uri-reference");
  }

  @Test
  void creationAcceptsAnOptionalUuidKey() {
    assertThat(creation.path("parameters")).anySatisfy(parameter -> {
      assertThat(parameter.path("name").asText()).isEqualTo("Idempotency-Key");
      assertThat(parameter.path("in").asText()).isEqualTo("header");
      assertThat(parameter.at("/schema/format").asText()).isEqualTo("uuid");
      assertThat(parameter.path("required").asBoolean()).isFalse();
    });
  }

  @ParameterizedTest
  @CsvSource({
      "post, 201, PaymentResponse", "post, 400, RejectedResponse",
      "post, 409, ErrorResponse", "post, 415, ErrorResponse", "post, 500, ErrorResponse",
      "post, 502, ErrorResponse", "post, 503, ErrorResponse", "post, 504, ErrorResponse",
      "get, 200, PaymentResponse", "get, 400, ErrorResponse",
      "get, 404, ErrorResponse", "get, 500, ErrorResponse"
  })
  void documentsJsonResponse(String method, String code, String model) {
    var operation = "post".equals(method) ? creation : lookup;
    var responses = operation.required("responses");
    var content = responses.required(code).required("content").required("application/json");
    assertThat(content.at("/schema/$ref").asText()).isEqualTo("#/components/schemas/" + model);
  }

  @Test
  void notAcceptableHasNoResponseBody() {
    assertThat(List.of(creation, lookup))
        .noneMatch(operation -> operation.requiredAt("/responses/406").has("content"));
  }

  @Test
  void processedAndRejectedPaymentsHaveDistinctStatuses() {
    var schemas = document.at("/components/schemas");
    var payment = schemas.required("PaymentResponse");
    var rejection = schemas.required("RejectedResponse");
    assertThat(payment.at("/properties/status/enum"))
        .isEqualTo(mapper.valueToTree(List.of("Authorized", "Declined")));
    assertThat(rejection.at("/properties/status/enum"))
        .isEqualTo(mapper.valueToTree(List.of("Rejected")));
  }

  @Test
  void paymentRequiresThePublicFieldsButAllowsAnOptionalReference() {
    var required = document.requiredAt("/components/schemas/PaymentResponse/required");
    assertThat(required).extracting(JsonNode::asText)
        .containsExactlyInAnyOrder("id", "status", "card_number_last_four", "expiry_month",
            "expiry_year", "currency", "amount");
  }
}
