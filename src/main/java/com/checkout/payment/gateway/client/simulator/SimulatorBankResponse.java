package com.checkout.payment.gateway.client.simulator;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import lombok.Getter;

/**
 * A single, unambiguous simulator decision. A decline may omit the authorization
 * code or supply a null code.
 */
@Getter
@JsonDeserialize(using = SimulatorBankResponse.Deserializer.class)
class SimulatorBankResponse {

  private final boolean authorized;
  private final String authorizationCode;

  private SimulatorBankResponse(boolean authorized, String authorizationCode) {
    this.authorized = authorized;
    this.authorizationCode = authorizationCode;
  }

  /** Applies strict document checks only to the bank's top-level response. */
  static final class Deserializer extends JsonDeserializer<SimulatorBankResponse> {

    private static final ObjectReader RESPONSE = new JsonMapper().readerFor(JsonNode.class)
        .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Override
    public SimulatorBankResponse deserialize(JsonParser parser, DeserializationContext context)
        throws IOException {
      JsonNode body = RESPONSE.readValue(parser);
      JsonNode decision = body.path("authorized");
      if (!decision.isBoolean()) {
        return context.reportInputMismatch(SimulatorBankResponse.class,
            "authorized must be a JSON boolean");
      }
      JsonNode code = body.get("authorization_code");
      if (code != null && !code.isNull() && !code.isTextual()) {
        return context.reportInputMismatch(SimulatorBankResponse.class,
            "authorization_code must be a JSON string");
      }
      return new SimulatorBankResponse(decision.booleanValue(),
          code == null ? null : code.textValue());
    }
  }
}
