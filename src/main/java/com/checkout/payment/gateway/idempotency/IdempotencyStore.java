package com.checkout.payment.gateway.idempotency;

import com.checkout.payment.gateway.client.BankErrorType;
import com.checkout.payment.gateway.exception.AcquiringBankException;
import com.checkout.payment.gateway.exception.IdempotencyKeyConflictException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.observability.IdempotencyResult;
import com.checkout.payment.gateway.observability.PaymentMetrics;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Single-merchant, process-local store for payment creation. Existing keys are never
 * evicted, even at capacity. Only state transitions hold the store lock.
 */
@Component
public final class IdempotencyStore {

  private final Map<UUID, Entry> entries = new HashMap<>();
  private final int maxEntries;
  private final PaymentMetrics metrics;

  public IdempotencyStore(@Value("${idempotency.max-entries:10000}") int maxEntries,
      PaymentMetrics metrics) {
    if (maxEntries <= 0) {
      throw new IllegalArgumentException("idempotency.max-entries must be positive");
    }
    this.maxEntries = maxEntries;
    this.metrics = Objects.requireNonNull(metrics);
  }

  /**
   * Runs the authorization and save operation once or replays its stored result.
   * The caller must validate the request and compute its fingerprint before calling.
   * Only a pool timeout guarantees that the bank request was never sent.
   *
   * @throws IdempotencyKeyConflictException for a different payload or active attempt
   * @throws CapacityExceededException if a new key cannot be admitted
   * @throws AcquiringBankException for an initial or replayed bank failure
   * @throws IllegalStateException when replaying an uncertain internal failure
   */
  public PaymentResponse execute(UUID key, PaymentFingerprint.Digest digest,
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
      outcome = new Completed(digest, response);
      return response;
    } catch (AcquiringBankException e) {
      outcome = e.getErrorType() == BankErrorType.CONNECTION_POOL_TIMEOUT
          ? new Retryable(digest) : new Unknown(digest, e.getErrorType());
      throw e;
    } finally {
      finish(key, attempt, outcome);
    }
  }

  private synchronized Entry acquire(UUID key, PaymentFingerprint.Digest digest) {
    Entry current = entries.get(key);
    if (current == null) {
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

  private synchronized void finish(UUID key, Entry attempt, Entry outcome) {
    // Object identity distinguishes successive attempts with the same digest.
    if (entries.get(key) != attempt) {
      throw new IllegalStateException("Payment attempt no longer owns this key");
    }
    entries.put(key, outcome);
  }

  private sealed interface Entry {
    PaymentFingerprint.Digest digest();
  }

  private record InProgress(PaymentFingerprint.Digest digest) implements Entry {}
  private record Retryable(PaymentFingerprint.Digest digest) implements Entry {}
  private record Completed(PaymentFingerprint.Digest digest, PaymentResponse response)
      implements Entry {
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
