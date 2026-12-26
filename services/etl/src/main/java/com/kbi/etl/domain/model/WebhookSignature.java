package com.kbi.etl.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * The signature of a webhook as the Standard Webhooks specification defines it: HMAC-SHA256 over
 * the ID, the time and the body, so none of them can be changed or sent again later.
 *
 * @param id the ID that the sender gave the event
 * @param timestamp when it was sent, in seconds since 1970
 * @param signatures one or more signatures separated by spaces; several while a key is replaced
 */
public record WebhookSignature(String id, String timestamp, String signatures) {

  private static final Duration TOLERANCE = Duration.ofMinutes(5);
  private static final Pattern SECONDS = Pattern.compile("[0-9]{1,11}");
  private static final String VERSION = "v1,";
  private static final int MAX_LENGTH = 256;
  private static final int MAX_SIGNATURES = 2000;

  /** Whether it was sent within the last 5 minutes and has the shape of the specification. */
  public boolean isCurrent(Instant now) {
    if (id.isEmpty() || id.length() > MAX_LENGTH || signatures.length() > MAX_SIGNATURES) {
      return false;
    }
    if (!SECONDS.matcher(timestamp).matches()) {
      return false;
    }
    Duration age = Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), now).abs();
    return age.compareTo(TOLERANCE) <= 0;
  }

  /** The text that the sender signs. */
  public String signedText(String body) {
    return id + "." + timestamp + "." + body;
  }

  /** Whether one of the signatures is the expected one, in base64. */
  public boolean contains(String expected) {
    byte[] wanted = ascii(VERSION + expected);
    boolean valid = false;
    for (String signature : signatures.split(" ", -1)) {
      // In constant time, so a signature cannot be found out byte by byte.
      valid |= MessageDigest.isEqual(wanted, ascii(signature));
    }
    return valid;
  }

  private static byte[] ascii(String text) {
    return text.getBytes(StandardCharsets.US_ASCII);
  }
}
