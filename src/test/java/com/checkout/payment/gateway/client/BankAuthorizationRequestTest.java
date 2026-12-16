package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BankAuthorizationRequestTest {

  private static final String PAN = "2222405343248877";
  private static final String CVV = "0987";

  private BankAuthorizationRequest.BankAuthorizationRequestBuilder validRequest() {
    return BankAuthorizationRequest.builder().cardNumber(PAN).expiryDate(YearMonth.of(2030, 4))
        .currency("EUR").amount(1).cvv(CVV);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "1234567890123", "12345678901234567890", "1234567890123a"})
  void rejectsInvalidCardNumbers(String number) {
    assertThatThrownBy(() -> validRequest().cardNumber(number).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Card number must contain 14 to 19 digits");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "12", "12345", "12a"})
  void rejectsInvalidCvv(String cvv) {
    assertThatThrownBy(() -> validRequest().cvv(cvv).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("CVV must contain three or four digits");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "gbp", "XYZ"})
  void rejectsUnsupportedCurrencies(String currency) {
    assertThatThrownBy(() -> validRequest().currency(currency).build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1})
  void rejectsNonPositiveAmounts(long amount) {
    assertThatThrownBy(() -> validRequest().amount(amount).build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsMissingOrMalformedExpiry() {
    assertThatThrownBy(() -> validRequest().expiryDate(null).build())
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> validRequest().expiryDate(YearMonth.of(10000, 1)).build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void protectsCardDetailsInLogsAndInternalJson() throws Exception {
    var builder = validRequest();
    var request = builder.build();
    assertThat(builder.toString()).doesNotContain(PAN, CVV, "2030");
    assertThat(request.toString()).contains("****8877").doesNotContain(PAN, CVV, "2030");
    assertThat(new ObjectMapper().writeValueAsString(request))
        .doesNotContain(PAN, CVV, "expiryDate", "cardNumber", "cvv");
  }
}
