package com.checkout.payment.gateway.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.IdempotencyKeyConflictException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class IdempotencyStoreTest {

  private static final Duration TTL = Duration.ofMinutes(15);
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
  private final Clock clock = mock(Clock.class);
  private final PaymentMetrics metrics = new PaymentMetrics(new SimpleMeterRegistry());
  private final IdempotencyStore store = new IdempotencyStore(2, TTL, clock, metrics);
  private final IdempotencyStore.Key key = newKey();
  private final PaymentFingerprint fingerprints = new PaymentFingerprint();
  private final PaymentFingerprint.Digest digest =
      fingerprints.compute(PaymentFingerprintTest.request());
  private final PaymentResponse payment = response(PaymentStatus.AUTHORIZED);

  @BeforeEach
  void setStartTime() {
    when(clock.instant()).thenReturn(START);
  }

  private static IdempotencyStore.Key newKey() {
    return new IdempotencyStore.Key("merchant", UUID.randomUUID());
  }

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
    when(clock.instant()).thenReturn(START.plus(TTL).plusSeconds(1));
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
    when(clock.instant()).thenReturn(START.plus(TTL));
    assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
        .isInstanceOf(IllegalStateException.class).isNotSameAs(failure);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void requiresPositiveCapacity(int capacity) {
    assertThatThrownBy(() -> new IdempotencyStore(capacity, TTL, clock, metrics))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, -1})
  void requiresPositiveTtl(long seconds) {
    assertThatThrownBy(() -> new IdempotencyStore(2, Duration.ofSeconds(seconds), clock, metrics))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("idempotency.ttl");
  }

  @ParameterizedTest
  @EnumSource(value = PaymentStatus.class, names = {"AUTHORIZED", "DECLINED"})
  void expiresFromCompletionWithoutExtendingOnReplay(PaymentStatus status) {
    var original = response(status);
    Instant finished = START.plusSeconds(10);
    store.execute(key, digest, () -> {
      when(clock.instant()).thenReturn(finished);
      return original;
    });
    when(clock.instant()).thenReturn(finished.plus(TTL).minusNanos(1));
    assertThat(store.execute(key, digest, () -> fail())).isSameAs(original);
    assertMismatch();

    when(clock.instant()).thenReturn(finished.plus(TTL));
    var changed = PaymentFingerprintTest.request();
    changed.setAmount(2000L);
    assertThat(store.execute(key, fingerprints.compute(changed), () -> payment)).isSameAs(payment);
  }

  @Test
  void expiresPoolTimeoutFingerprintAndReclaimsRetryableEntriesAtCapacity() {
    for (var timedOut : new IdempotencyStore.Key[] {key, newKey()}) {
      assertThatThrownBy(() -> store.execute(timedOut, digest, () -> {
        throw new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool");
      })).isInstanceOf(AcquiringBankException.class);
    }
    assertMismatch();
    when(clock.instant()).thenReturn(START.plus(TTL));
    var changed = PaymentFingerprintTest.request();
    changed.setAmount(2000L);
    assertThat(store.execute(key, fingerprints.compute(changed), () -> payment)).isSameAs(payment);
    assertThat(store.execute(newKey(), digest, () -> payment)).isSameAs(payment);
  }

  @Test
  void successfulRetryStartsItsOwnRetentionWindow() {
    assertThatThrownBy(() -> store.execute(key, digest, () -> {
      throw new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool");
    })).isInstanceOf(AcquiringBankException.class);
    when(clock.instant()).thenReturn(START.plusSeconds(1));
    store.execute(key, digest, () -> payment);
    when(clock.instant()).thenReturn(START.plus(TTL));
    assertThat(store.execute(key, digest, () -> fail())).isSameAs(payment);
    when(clock.instant()).thenReturn(START.plus(TTL).plusSeconds(1));
    var next = response(PaymentStatus.DECLINED);
    assertThat(store.execute(key, digest, () -> next)).isSameAs(next);
  }

  @Test
  void reclaimsOnlyExpiredMerchantKeysAtCapacity() {
    var other = new IdempotencyStore.Key("other", key.id());
    store.execute(key, digest, () -> payment);
    when(clock.instant()).thenReturn(START.plusSeconds(1));
    var later = response(PaymentStatus.DECLINED);
    store.execute(other, digest, () -> later);
    when(clock.instant()).thenReturn(START.plus(TTL));
    assertThat(store.execute(newKey(), digest, () -> payment)).isSameAs(payment);
    assertThat(store.execute(other, digest, () -> fail())).isSameAs(later);
    assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
        .isInstanceOf(IdempotencyStore.CapacityExceededException.class);
  }

  @Test
  void capacitySweepProtectsUnknownAndActiveAttemptsPastTtl() {
    var unknown = newKey();
    assertThatThrownBy(() -> store.execute(unknown, digest, () -> {
      throw new AcquiringBankException(BankErrorType.READ_TIMEOUT, "timeout");
    })).isInstanceOf(AcquiringBankException.class);
    store.execute(key, digest, () -> {
      when(clock.instant()).thenReturn(START.plus(TTL).plusSeconds(1));
      assertThatThrownBy(() -> store.execute(newKey(), digest, () -> fail()))
          .isInstanceOf(IdempotencyStore.CapacityExceededException.class);
      assertThatThrownBy(() -> store.execute(unknown, digest, () -> fail()))
          .isInstanceOf(AcquiringBankException.class);
      assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
          .isInstanceOf(IdempotencyKeyConflictException.class);
      return payment;
    });
  }

  @Test
  void concurrentRequestsAfterExpiryRunOnlyOneNewAuthorization() throws Exception {
    store.execute(key, digest, () -> payment);
    when(clock.instant()).thenReturn(START.plus(TTL));
    var next = response(PaymentStatus.DECLINED);
    var calls = new AtomicInteger();
    int workers = 8;
    var ready = new CountDownLatch(workers);
    var executor = Executors.newFixedThreadPool(workers);
    var results = new ArrayList<Future<PaymentResponse>>();
    try {
      for (int i = 0; i < workers; i++) {
        results.add(executor.submit(() -> {
          ready.countDown();
          assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
          try {
            return store.execute(key, digest, () -> {
              calls.incrementAndGet();
              return next;
            });
          } catch (IdempotencyKeyConflictException conflict) {
            assertThat(conflict)
                .hasMessage(IdempotencyKeyConflictException.inProgress().getMessage());
            return null;
          }
        }));
      }
      for (var result : results) {
        var response = result.get(5, TimeUnit.SECONDS);
        if (response != null) {
          assertThat(response).isSameAs(next);
        }
      }
      assertThat(calls.get()).isOne();
      assertThat(store.execute(key, digest, () -> fail())).isSameAs(next);
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void refusesNewKeysAtCapacityWithoutEvictingPreviousResults() {
    store.execute(key, digest, () -> payment);
    store.execute(newKey(), digest, () -> payment);
    assertThatThrownBy(() -> store.execute(newKey(), digest, () -> fail()))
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
      when(clock.instant()).thenReturn(START.plus(TTL).plusSeconds(1));
      assertMismatch();
      assertThatThrownBy(() -> store.execute(key, digest, () -> fail()))
          .isInstanceOf(IdempotencyKeyConflictException.class)
          .hasMessage(IdempotencyKeyConflictException.inProgress().getMessage());
      var another = response(PaymentStatus.DECLINED);
      assertThat(store.execute(newKey(), digest, () -> another)).isSameAs(another);
      release.countDown();
      assertThat(first.get(5, TimeUnit.SECONDS)).isSameAs(payment);
      assertThat(store.execute(key, digest, () -> fail())).isSameAs(payment);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }
}
