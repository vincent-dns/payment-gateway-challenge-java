package com.checkout.payment.gateway.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

public class CardNumbersTest {

  @ParameterizedTest(name = "invalid card input #{index}")
  @ValueSource(strings = {
      "A222405343248877", "222240534324ABCD", "222240534324 877", "222240534324-877",
      "222240534324\n877", "222240534324\r877", "222240534324\t877", "222240534324\000877",
      "2222405343248877\n", "222240534324\uFF11877"
  })
  void neverExposesMalformedInput(String cardNumber) {
    assertThat(CardNumbers.mask(cardNumber)).isNull();
    assertThatThrownBy(() -> CardNumbers.lastFour(cardNumber))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageNotContaining(cardNumber);
  }

  @Nested
  class LastFour {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "2222405343248877, 8877",       // 16 digits
        "22224053432488, 2488",         // 14 digits (minimum allowed length)
        "2222405343248877123, 7123",    // 19 digits (maximum allowed length)
        "1234, 1234"                    // exactly four characters
    })
    void returnsLastFourDigits(String cardNumber, String expected) {
      assertThat(CardNumbers.lastFour(cardNumber)).isEqualTo(expected);
    }

    @Test
    void keepsLeadingZeros() {
      assertThat(CardNumbers.lastFour("2222405343240123")).isEqualTo("0123");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1", "123"})
    void rejectsNullOrTooShortInput(String cardNumber) {
      assertThatThrownBy(() -> CardNumbers.lastFour(cardNumber))
          .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void exceptionMessageDoesNotExposeInput() {
      assertThatThrownBy(() -> CardNumbers.lastFour("987"))
          .hasMessageNotContaining("987");
    }
  }

  @Nested
  class Mask {

    @ParameterizedTest
    @ValueSource(strings = {"12345678900000", "1234567890123450000"})
    void masksFullCardNumbersAtLengthBoundaries(String cardNumber) {
      assertThat(CardNumbers.mask(cardNumber)).isEqualTo("****0000");
    }

    @Test
    void masksAllButLastFourDigits() {
      assertThat(CardNumbers.mask("2222405343248877"))
          .isEqualTo("****8877")
          .doesNotContain("22224053");
    }

    @Test
    void keepsLeadingZerosInVisiblePart() {
      assertThat(CardNumbers.mask("2222405343240123")).isEqualTo("****0123");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1", "123", "1234", "1234567890123", "12345678901234567890"})
    void returnsNullWhenInputCannotBeMaskedSafely(String cardNumber) {
      assertThat(CardNumbers.mask(cardNumber)).isNull();
    }
  }

}
