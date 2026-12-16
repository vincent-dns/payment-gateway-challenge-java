package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BankAuthorizationResultTest {

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t\n"})
  void rejectsApprovalWithoutAValidCode(String code) {
    assertThatThrownBy(() -> BankAuthorizationResult.approved(code))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
