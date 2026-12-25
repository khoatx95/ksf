package com.kbi.factory.adapter.out.crypto;

import com.kbi.factory.application.port.out.WebhookAuthenticator;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;

/** The signature GitHub puts on a webhook: an HMAC-SHA256 of the body with the shared secret. */
public final class HmacWebhookAuthenticator implements WebhookAuthenticator {

  private static final String ALGORITHM = "HmacSHA256";
  private static final String PREFIX = "sha256=";

  private final SecretKeySpec key;

  /** Checks signatures made with the secret. */
  public HmacWebhookAuthenticator(String secret) {
    this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
  }

  /** Compares in constant time, so a signature cannot be found out byte by byte. */
  @Override
  public boolean signs(byte[] body, @Nullable String signature) {
    if (signature == null || !signature.startsWith(PREFIX)) {
      return false;
    }
    byte[] claimed = signature.substring(PREFIX.length()).getBytes(StandardCharsets.US_ASCII);
    byte[] expected = HexFormat.of().formatHex(sign(body)).getBytes(StandardCharsets.US_ASCII);
    return MessageDigest.isEqual(expected, claimed);
  }

  private byte[] sign(byte[] body) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return mac.doFinal(body);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC-SHA256 is not available", e);
    }
  }
}
