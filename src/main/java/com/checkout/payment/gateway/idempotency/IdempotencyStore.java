package com.checkout.payment.gateway.idempotency;

import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.IdempotencyKeyConflictException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.observability.IdempotencyResult;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Process-local store with merchant-scoped keys and shared capacity. Completed and
 * retryable attempts expire after a fixed window. Active and uncertain attempts
 * remain protected. Bank calls run outside the store lock.
 */
@Component
public final class IdempotencyStore {

  /** Identifies one payment intent within a merchant's namespace. */
  public record Key(String merchantId, UUID id) {
    public Key {
      Objects.requireNonNull(merchantId);
      Objects.requireNonNull(id);
    }
  }

  private final Map<Key, Entry> entries = new HashMap<>();

  private final int maxEntries;
  private final Duration ttl;
  private final Clock clock;

  private final PaymentMetrics metrics;

  public IdempotencyStore(@Value("${idempotency.max-entries}") int maxEntries,
      @Value("${idempotency.ttl}") Duration ttl, Clock clock, PaymentMetrics metrics) {
    if (maxEntries <= 0) {
      throw new IllegalArgumentException("idempotency.max-entries must be positive");
    }
    if (ttl.isZero() || ttl.isNegative()) {
      throw new IllegalArgumentException("idempotency.ttl must be positive");
    }
    this.maxEntries = maxEntries;
    this.ttl = ttl;
    this.clock = Objects.requireNonNull(clock);
    this.metrics = Objects.requireNonNull(metrics);
  }

  /**
   * Replays a completed decision within its retention window without extending it.
   * An expired key starts a new attempt, even if the payment details have changed.
   * The caller must validate the request and compute its fingerprint before calling.
   * Only a pool timeout guarantees that the bank request was never sent.
   *
   * @throws IdempotencyKeyConflictException for a different payload or active attempt
   * @throws CapacityExceededException if a new key cannot be admitted
   * @throws AcquiringBankException for an initial or replayed bank failure
   * @throws IllegalStateException when replaying an uncertain internal failure
   */
  public PaymentResponse execute(Key key, PaymentFingerprint.Digest digest,
      Supplier<PaymentResponse> operation) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(digest);
    Objects.requireNonNull(operation);
    Entry attempt = acquire(key, digest);
    if (attempt instanceof Completed completed) {
      metrics.record(IdempotencyResult.COMPLETED);
      return completed.response();
    }
    Entry outcome = new Unknown(digest, null);
    try {
      PaymentResponse response = Objects.requireNonNull(operation.get());
      outcome = new Completed(digest, response, clock.instant());
      return response;
    } catch (AcquiringBankException e) {
      outcome = e.getErrorType() == BankErrorType.CONNECTION_POOL_TIMEOUT
          ? new Retryable(digest, clock.instant()) : new Unknown(digest, e.getErrorType());
      throw e;
    } finally {
      finish(key, attempt, outcome);
    }
  }

  private boolean isExpired(Entry entry, Instant now) {
    if (entry instanceof Expirable timed) {
      return Duration.between(timed.finishedAt(), now).compareTo(ttl) >= 0;
    }
    return false;
  }

  private synchronized Entry acquire(Key key, PaymentFingerprint.Digest digest) {
    Instant now = clock.instant();
    Entry current = entries.get(key);
    if (isExpired(current, now)) {
      entries.remove(key);
      current = null;
    }
    if (current == null) {
      // Scan other keys only when a new reservation needs space.
      if (entries.size() >= maxEntries) {
        entries.values().removeIf(entry -> isExpired(entry, now));
      }
      if (entries.size() >= maxEntries) {
        throw new CapacityExceededException();
      }
    } else {
      if (!current.digest().equals(digest)) {
        metrics.record(IdempotencyResult.PAYLOAD_MISMATCH);
        throw IdempotencyKeyConflictException.payloadMismatch();
      }
      if (current instanceof InProgress) {
        metrics.record(IdempotencyResult.IN_PROGRESS);
        throw IdempotencyKeyConflictException.inProgress();
      }
      if (current instanceof Completed) {
        return current;
      }
      if (current instanceof Unknown unknown) {
        metrics.record(IdempotencyResult.UNKNOWN);
        if (unknown.errorType() == null) {
          throw new IllegalStateException("Previous payment outcome could not be confirmed");
        }
        throw new AcquiringBankException(unknown.errorType(), "Previous bank outcome is unknown");
      }
    }
    Entry attempt = new InProgress(digest);
    entries.put(key, attempt);
    return attempt;
  }

  private synchronized void finish(Key key, Entry attempt, Entry outcome) {
    // Object identity distinguishes successive attempts with the same digest.
    if (entries.get(key) != attempt) {
      throw new IllegalStateException("Payment attempt no longer owns this key");
    }
    entries.put(key, outcome);
  }

  private sealed interface Entry {
    PaymentFingerprint.Digest digest();
  }

  private sealed interface Expirable extends Entry {
    Instant finishedAt();
  }

  private record InProgress(PaymentFingerprint.Digest digest) implements Entry {}
  private record Retryable(PaymentFingerprint.Digest digest, Instant finishedAt)
      implements Expirable {}
  private record Completed(PaymentFingerprint.Digest digest, PaymentResponse response,
      Instant finishedAt) implements Expirable {
    @Override
    public String toString() {
      return "Completed[redacted]";
    }
  }
  private record Unknown(PaymentFingerprint.Digest digest, BankErrorType errorType)
      implements Entry {}

  /** Signals that the store cannot safely admit another key. */
  public static final class CapacityExceededException extends RuntimeException {
    private CapacityExceededException() {
      super("Payment idempotency capacity exceeded");
    }
  }
}
