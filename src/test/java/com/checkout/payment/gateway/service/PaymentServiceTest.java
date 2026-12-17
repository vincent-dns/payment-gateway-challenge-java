package com.checkout.payment.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankAuthorizationResult;
import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.IdempotencyKeyConflictException;
import com.checkout.payment.gateway.exception.InvalidIdempotencyKeyException;
import com.checkout.payment.gateway.idempotency.IdempotencyStore;
import com.checkout.payment.gateway.idempotency.PaymentFingerprint;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.observability.IdempotencyResult;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import com.checkout.payment.gateway.observability.PaymentOutcome;
import com.checkout.payment.gateway.repository.PaymentRepository;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class PaymentServiceTest {

  private final AcquiringBankClient bank = mock(AcquiringBankClient.class);
  private final PaymentRepository repository = spy(new PaymentRepository());
  private final PaymentMetrics metrics = mock(PaymentMetrics.class);
  private final PaymentService service = new PaymentService(repository, bank, metrics,
      Clock.systemUTC(), new IdempotencyStore(2, metrics), new PaymentFingerprint());
  private final String key = UUID.randomUUID().toString();

  private static PaymentRequest request() {
    PaymentRequest request = new PaymentRequest();
    request.setCardNumber("2222405343248877");
    request.setExpiryMonth(12);
    request.setExpiryYear(2099);
    request.setAmount(1050L);
    request.setCurrency("GBP");
    request.setCvv("123");
    return request;
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void replaysDecisionWithoutRepeatingSideEffects(boolean approved) {
    when(bank.authorize(any())).thenReturn(approved
        ? BankAuthorizationResult.approved("abc") : BankAuthorizationResult.declined());
    var first = service.processPayment(request(), key);
    var retry = request();
    retry.setCvv("456");
    assertThat(service.processPayment(retry, key.toUpperCase())).isEqualTo(first);
    assertThat(repository.get(first.getId())).isPresent();
    verify(bank).authorize(any());
    verify(repository).add(any());
    verify(metrics).record(IdempotencyResult.COMPLETED);
    verify(metrics).record(approved ? PaymentOutcome.AUTHORIZED : PaymentOutcome.DECLINED);
  }

  @Test
  void missingKeysAlwaysStartIndependentPayments() {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.declined());
    var first = service.processPayment(request(), null);
    assertThat(service.processPayment(request(), null).getId()).isNotEqualTo(first.getId());
    verify(bank, times(2)).authorize(any());
    verify(repository, times(2)).add(any());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "1-2-3-4-5", "bad-key", "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa "})
  void rejectsMalformedKeysBeforeAuthorization(String invalid) {
    assertThatThrownBy(() -> service.processPayment(request(), invalid))
        .isInstanceOf(InvalidIdempotencyKeyException.class);
    verifyNoInteractions(bank, repository, metrics);
  }

  @Test
  void changedAmountConflictsWithoutReplacingOriginalDecision() {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.declined());
    var first = service.processPayment(request(), key);
    var changed = request();
    changed.setAmount(2000L);
    assertThatThrownBy(() -> service.processPayment(changed, key))
        .isInstanceOf(IdempotencyKeyConflictException.class)
        .hasMessage(IdempotencyKeyConflictException.payloadMismatch().getMessage());
    assertThat(service.processPayment(request(), key)).isEqualTo(first);
    verify(metrics).record(IdempotencyResult.PAYLOAD_MISMATCH);
    verify(metrics).record(IdempotencyResult.COMPLETED);
    verify(bank).authorize(any());
  }

  @Test
  void fullStoreRejectsOnlyNewKeysAndKeepsIndependentDecisions() {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"),
        BankAuthorizationResult.declined());
    String otherKey = UUID.randomUUID().toString();
    var first = service.processPayment(request(), key);
    var second = service.processPayment(request(), otherKey);
    assertThat(second.getId()).isNotEqualTo(first.getId());
    assertThatThrownBy(() -> service.processPayment(request(), UUID.randomUUID().toString()))
        .isInstanceOf(IdempotencyStore.CapacityExceededException.class);
    assertThat(service.processPayment(request(), otherKey)).isEqualTo(second);
    assertThat(service.processPayment(request(), key)).isEqualTo(first);
    assertThat(service.processPayment(request(), null).getId())
        .isNotIn(first.getId(), second.getId());

    verify(bank, times(3)).authorize(any());
    verify(repository, times(3)).add(any());
    verify(metrics).record(PaymentOutcome.AUTHORIZED);
    verify(metrics, times(2)).record(PaymentOutcome.DECLINED);
    verify(metrics, times(2)).record(IdempotencyResult.COMPLETED);
    verifyNoMoreInteractions(metrics);
  }

  @Test
  void poolTimeoutKeepsOriginalFingerprintAndAllowsMatchingRetry() {
    var timeout = new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool");
    when(bank.authorize(any())).thenThrow(timeout)
        .thenReturn(BankAuthorizationResult.approved("abc"));
    assertThatThrownBy(() -> service.processPayment(request(), key)).isSameAs(timeout);
    var changed = request();
    changed.setReference("another-order");
    assertThatThrownBy(() -> service.processPayment(changed, key))
        .isInstanceOf(IdempotencyKeyConflictException.class);
    verifyNoInteractions(repository);
    var retry = service.processPayment(request(), key);
    assertThat(service.processPayment(request(), key)).isEqualTo(retry);
    verify(bank, times(2)).authorize(any());
    verify(repository).add(any());
    verify(metrics).record(PaymentOutcome.BANK_ERROR);
    verify(metrics).record(PaymentOutcome.AUTHORIZED);
    verify(metrics).record(IdempotencyResult.PAYLOAD_MISMATCH);
    verify(metrics).record(IdempotencyResult.COMPLETED);
    verifyNoMoreInteractions(metrics);
  }

  @Test
  void failedSaveAfterApprovalBlocksAnotherAuthorization() {
    when(bank.authorize(any())).thenReturn(BankAuthorizationResult.approved("abc"));
    var failure = new IllegalStateException("storage unavailable");
    doThrow(failure).when(repository).add(any());

    assertThatThrownBy(() -> service.processPayment(request(), key)).isSameAs(failure);
    assertThatThrownBy(() -> service.processPayment(request(), key))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("storage unavailable");
    verify(bank).authorize(any());
    verify(repository).add(any());
    verify(metrics).record(IdempotencyResult.UNKNOWN);
    verify(metrics, never()).record(PaymentOutcome.BANK_ERROR);
  }

  @ParameterizedTest
  @EnumSource(value = BankErrorType.class, mode = EnumSource.Mode.EXCLUDE,
      names = "CONNECTION_POOL_TIMEOUT")
  void uncertainBankErrorIsReplayedWithoutAnotherAuthorization(BankErrorType type) {
    when(bank.authorize(any())).thenThrow(new AcquiringBankException(type, "bank failure"));
    for (int i = 0; i < 2; i++) {
      assertThatThrownBy(() -> service.processPayment(request(), key))
          .isInstanceOfSatisfying(AcquiringBankException.class,
              e -> assertThat(e.getErrorType()).isEqualTo(type));
    }
    verify(bank).authorize(any());
    verify(metrics).record(IdempotencyResult.UNKNOWN);
    verify(metrics).record(PaymentOutcome.BANK_ERROR);
    verifyNoInteractions(repository);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void onlyOneCallerAuthorizesWhileAnotherKeyCanProgress(boolean afterPoolTimeout)
      throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var stub = when(bank.authorize(any()));
    if (afterPoolTimeout) {
      stub = stub.thenThrow(
          new AcquiringBankException(BankErrorType.CONNECTION_POOL_TIMEOUT, "pool"));
    }
    stub.thenAnswer(invocation -> {
      entered.countDown();
      assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
      return BankAuthorizationResult.approved("abc");
    }).thenReturn(BankAuthorizationResult.declined());
    if (afterPoolTimeout) {
      assertThatThrownBy(() -> service.processPayment(request(), key))
          .isInstanceOf(AcquiringBankException.class);
    }

    var executor = Executors.newFixedThreadPool(2);
    try {
      var owner = executor.submit(() -> service.processPayment(request(), key));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      var competing = executor.submit(() -> {
        assertThatThrownBy(() -> service.processPayment(request(), key))
            .isInstanceOf(IdempotencyKeyConflictException.class)
            .hasMessage(IdempotencyKeyConflictException.inProgress().getMessage());
        var changed = request();
        changed.setAmount(2000L);
        assertThatThrownBy(() -> service.processPayment(changed, key))
            .isInstanceOf(IdempotencyKeyConflictException.class)
            .hasMessage(IdempotencyKeyConflictException.payloadMismatch().getMessage());
        return service.processPayment(request(), UUID.randomUUID().toString());
      });
      var other = competing.get(5, TimeUnit.SECONDS);
      release.countDown();
      var first = owner.get(5, TimeUnit.SECONDS);
      assertThat(other.getId()).isNotEqualTo(first.getId());
      assertThat(service.processPayment(request(), key)).isEqualTo(first);
      verify(bank, times(afterPoolTimeout ? 3 : 2)).authorize(any());
      verify(repository, times(2)).add(any());
      verify(metrics).record(IdempotencyResult.IN_PROGRESS);
      verify(metrics).record(IdempotencyResult.PAYLOAD_MISMATCH);
      verify(metrics).record(IdempotencyResult.COMPLETED);
      verify(metrics).record(PaymentOutcome.AUTHORIZED);
      verify(metrics).record(PaymentOutcome.DECLINED);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }
}
