package com.checkout.payment.gateway.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.enums.PaymentStatus;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentTest {

  private Payment.PaymentBuilder paymentBuilder() {
    return Payment.builder()
        .id(UUID.randomUUID())
        .status(PaymentStatus.AUTHORIZED)
        .merchantId("merchant-123")
        .merchantReference("order-456")
        .currency("GBP")
        .amount(1050L)
        .expiryMonth(4)
        .expiryYear(2099)
        .cardNumberLastFour("0001")
        .createdAt(Instant.parse("2026-01-01T00:00:00Z"));
  }

  @Test
  void paymentIsFinalAndAllInstanceFieldsArePrivateAndFinal() {
    assertThat(Modifier.isFinal(Payment.class.getModifiers())).isTrue();
    assertThat(Payment.class.getDeclaredFields())
        .filteredOn(field -> !Modifier.isStatic(field.getModifiers()))
        .allMatch(field -> Modifier.isPrivate(field.getModifiers())
            && Modifier.isFinal(field.getModifiers()));
  }

  @Test
  void reusingBuilderCannotChangeAnExistingPayment() {
    var builder = paymentBuilder();
    Payment original = builder.build();
    Payment changed = builder.amount(2000L).status(PaymentStatus.DECLINED).build();

    assertThat(original).extracting(Payment::getAmount, Payment::getStatus)
        .containsExactly(1050L, PaymentStatus.AUTHORIZED);
    assertThat(changed).isNotEqualTo(original);
  }

  @Test
  void omittingRequiredCreationTimeFailsAtBuild() {
    var builder = Payment.builder()
        .id(UUID.randomUUID()).status(PaymentStatus.DECLINED)
        .merchantId("merchant-123").currency("GBP").cardNumberLastFour("0001");
    assertThatThrownBy(builder::build).isInstanceOf(NullPointerException.class)
        .hasMessageContaining("createdAt");
  }

  @Test
  void diagnosticOutputOmitsMerchantAndCardData() {
    var builder = paymentBuilder();
    Payment payment = builder.build();
    assertThat(payment.toString()).isEqualTo("Payment(id=" + payment.getId()
        + ", status=" + payment.getStatus() + ")");
    assertThat(builder.toString()).isEqualTo("PaymentBuilder[redacted]");
  }
}
