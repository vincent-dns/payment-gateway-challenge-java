package com.checkout.payment.gateway.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;

import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.IdempotencyKeyConflictException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class IdempotencyStoreTest {

  private final PaymentMetrics metrics = new PaymentMetrics(new SimpleMeterRegistry());
  private final IdempotencyStore store = new IdempotencyStore(2, metrics);
  private final UUID key = UUID.randomUUID();
  private final PaymentFingerprint fingerprints = new PaymentFingerprint();
  private final PaymentFingerprint.Digest digest =
      fingerprints.compute(PaymentFingerprintTest.request());
  private final PaymentResponse payment = response(PaymentStatus.AUTHORIZED);

  private static PaymentResponse response(PaymentStatus status) {
    return PaymentResponse.builder().id(UUID.randomUUID()).status(status).amount(1050)
        .currency("GBP").expiryMonth(12).expiryYear(2099).cardNumberLastFour("0001").build();
  }

  private void assertMismatch() {
    var changed = PaymentFingerprintTest.request();
    changed.setAmount(2000L);
    assertThatThrownBy(() -> store.execute(key, fingerprints.compute(changed), () -> fail()))
        .isInstanceOf(IdempotencyKeyConflictException.class)
        .hasMessage(IdempotencyKeyConflictException.payloadMismatch().getMessage());
  }

  @ParameterizedTest
  @EnumSource(value = PaymentStatus.class, names = {"AUTHORIZED", "DECLINED"})
  void replaysStoredDecisionAndRejectsChangedPayload(PaymentStatus status) {
    var result = response(status);
    assertThat(store.execute(key, digest, () -> result)).isSameAs(result);
    assertMismatch();
    assertThat(store.execute(key, digest, () -> fail())).isSameAs(result);
  }

  @Test
  void onlyPoolTimeoutAllowsAnotherAttemptWithTheSamePayload() {
    var failure = new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool");
    assertThatThrownBy(() -> store.execute(key, digest, () -> {
      throw failure;
    })).isSameAs(failure);
    assertMismatch();
    assertThat(store.execute(key, digest, () -> payment)).isSameAs(payment);
    assertThat(store.execute(key, digest, () -> fail())).isSameAs(payment);
  }

  @ParameterizedTest
  @EnumSource(value = BankErrorType.class, mode = EnumSource.Mode.EXCLUDE,
      names = "CONNECTION_POOL_TIMEOUT")
  void replaysUncertainBankErrorsWithoutRetainingTheException(BankErrorType type) {
    var error = new AcquiringBankException(type, "private", new RuntimeException("details"));
    assertThatThrownBy(() -> store.execute(key, digest, () -> {
      throw error;
    })).isSameAs(error);
    assertMismatch();
    assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
        .isInstanceOfSatisfying(AcquiringBankException.class,
            e -> assertThat(e.getErrorType()).isEqualTo(type))
        .isNotSameAs(error).hasNoCause().hasMessageNotContaining("private");
  }

  @Test
  void blocksReauthorizationAfterPersistenceFailure() {
    var failure = new IllegalStateException("save failed");
    assertThatThrownBy(() -> store.execute(key, digest, () -> {
      throw failure;
    })).isSameAs(failure);
    assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
        .isInstanceOf(IllegalStateException.class).isNotSameAs(failure);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void requiresPositiveCapacity(int capacity) {
    assertThatThrownBy(() -> new IdempotencyStore(capacity, metrics))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void refusesNewKeysAtCapacityWithoutEvictingPreviousResults() {
    store.execute(key, digest, () -> payment);
    store.execute(UUID.randomUUID(), digest, () -> payment);
    assertThatThrownBy(() -> store.execute(UUID.randomUUID(), digest, () -> fail()))
        .isInstanceOf(IdempotencyStore.CapacityExceededException.class);
    assertThat(store.execute(key, digest, () -> fail())).isSameAs(payment);
    assertMismatch();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void concurrentDuplicateConflictsWhileAnotherKeyCanComplete(boolean retry) throws Exception {
    if (retry) {
      var failure = new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool");
      assertThatThrownBy(() -> store.execute(key, digest, () -> {
        throw failure;
      })).isSameAs(failure);
    }
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var executor = Executors.newSingleThreadExecutor();
    try {
      var first = executor.submit(() -> store.execute(key, digest, () -> {
        started.countDown();
        try {
          assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new AssertionError(e);
        }
        return payment;
      }));
      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
      assertMismatch();
      assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
          .isInstanceOf(IdempotencyKeyConflictException.class)
          .hasMessage(IdempotencyKeyConflictException.inProgress().getMessage());
      var another = response(PaymentStatus.DECLINED);
      assertThat(store.execute(UUID.randomUUID(), digest, () -> another)).isSameAs(another);
      release.countDown();
      assertThat(first.get(5, TimeUnit.SECONDS)).isSameAs(payment);
      assertThat(store.execute(key, digest, () -> fail())).isSameAs(payment);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }
}
