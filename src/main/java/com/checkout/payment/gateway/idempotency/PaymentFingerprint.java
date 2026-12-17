package com.checkout.payment.gateway.idempotency;

import com.checkout.payment.gateway.model.PaymentRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Identifies a validated payment intent using a key scoped to this application instance.
 * The full card number distinguishes cards with identical suffixes. CVV is never hashed.
 */
@Component
public final class PaymentFingerprint {

  private static final String ALGORITHM = "HmacSHA256";
  private static final byte VERSION = 1;
  private final SecretKey key;

  public PaymentFingerprint() {
    try {
      KeyGenerator generator = KeyGenerator.getInstance(ALGORITHM);
      generator.init(256);
      key = generator.generateKey();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Cannot initialize payment fingerprint key", e);
    }
  }

  /** Computes a digest from validated fields in a fixed order, independent of JSON formatting. */
  public Digest compute(PaymentRequest request) {
    Mac mac;
    try {
      mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Cannot initialize payment fingerprint", e);
    }
    mac.update(VERSION);
    updateString(mac, request.getCardNumber());
    mac.update(ByteBuffer.allocate(2 * Integer.BYTES)
        .putInt(request.getExpiryYear()).putInt(request.getExpiryMonth()).array());
    updateString(mac, request.getCurrency());
    mac.update(ByteBuffer.allocate(Long.BYTES).putLong(request.getAmount()).array());
    String reference = request.getReference();
    mac.update((byte) (reference == null ? 0 : 1));
    if (reference != null) {
      updateString(mac, reference);
    }
    return new Digest(mac.doFinal());
  }

  private static void updateString(Mac mac, String value) {
    byte[] bytes = Objects.requireNonNull(value).getBytes(StandardCharsets.UTF_8);
    mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
    mac.update(bytes);
  }

  /** Opaque comparison value. Neither the digest bytes nor the input are exposed. */
  public static final class Digest {
    private final byte[] bytes;

    private Digest(byte[] bytes) {
      this.bytes = bytes;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Digest digest && MessageDigest.isEqual(bytes, digest.bytes);
    }

    @Override
    public int hashCode() {
      return Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
      return "PaymentFingerprint[redacted]";
    }
  }
}
