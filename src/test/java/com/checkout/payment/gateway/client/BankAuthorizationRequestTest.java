package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BankAuthorizationRequestTest {

  private static final String PAN = "2222405343248877";
  private static final String CVV = "0987";

  private BankAuthorizationRequest.BankAuthorizationRequestBuilder validRequest() {
    return BankAuthorizationRequest.builder().cardNumber(PAN).expiryDate(YearMonth.of(2030, 4))
        .currency("EUR").amount(1).cvv(CVV);
  }

  @Test
  void rejectsMissingCardNumber() {
    assertThatThrownBy(() -> validRequest().cardNumber(null).build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("cardNumber");
  }

  @Test
  void rejectsMissingExpiryDate() {
    assertThatThrownBy(() -> validRequest().expiryDate(null).build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("expiryDate");
  }

  @Test
  void rejectsMissingCurrency() {
    assertThatThrownBy(() -> validRequest().currency(null).build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("currency");
  }

  @Test
  void rejectsMissingCvv() {
    assertThatThrownBy(() -> validRequest().cvv(null).build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("cvv");
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1})
  void rejectsNonPositiveAmounts(long amount) {
    assertThatThrownBy(() -> validRequest().amount(amount).build())
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsOmittedAmount() {
    var builder = BankAuthorizationRequest.builder().cardNumber(PAN)
        .expiryDate(YearMonth.of(2030, 4)).currency("EUR").cvv(CVV);
    assertThatThrownBy(builder::build)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Amount must be positive");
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
