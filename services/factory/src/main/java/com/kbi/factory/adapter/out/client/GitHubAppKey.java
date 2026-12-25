package com.kbi.factory.adapter.out.client;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * The identity of the factory's GitHub App: its ID and private key, which sign the short-lived
 * tokens that GitHub trades for installation tokens.
 */
public final class GitHubAppKey {

  private static final Pattern APP_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
  private static final String PKCS1 = "RSA PRIVATE KEY";

  /** DER of the AlgorithmIdentifier of rsaEncryption, which PKCS#8 puts before the key. */
  private static final byte[] RSA_ALGORITHM = {
    0x30,
    0x0d,
    0x06,
    0x09,
    0x2a,
    (byte) 0x86,
    0x48,
    (byte) 0x86,
    (byte) 0xf7,
    0x0d,
    0x01,
    0x01,
    0x01,
    0x05,
    0x00
  };

  /** GitHub refuses a token that lives longer than ten minutes, or that its clock sees as new. */
  private static final Duration LIFETIME = Duration.ofMinutes(8);

  private static final Duration CLOCK_DRIFT = Duration.ofSeconds(60);

  private final String appId;
  private final PrivateKey key;

  private GitHubAppKey(String appId, PrivateKey key) {
    this.appId = appId;
    this.key = key;
  }

  /**
   * Reads the key as GitHub hands it out (PKCS#1 PEM) or as PKCS#8. A literal {@code \n}, as a
   * value in an environment variable may hold, ends a line.
   */
  public static GitHubAppKey of(String appId, String pem) {
    if (!APP_ID.matcher(appId).matches()) {
      throw new IllegalArgumentException("The GitHub App ID is not an ID");
    }
    String text = pem.replace("\\n", "\n");
    byte[] der =
        Base64.getMimeDecoder()
            .decode(text.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", ""));
    try {
      return new GitHubAppKey(
          appId,
          KeyFactory.getInstance("RSA")
              .generatePrivate(new PKCS8EncodedKeySpec(text.contains(PKCS1) ? wrapped(der) : der)));
    } catch (GeneralSecurityException e) {
      // The cause says what is wrong with the form; it does not quote the key.
      throw new IllegalArgumentException("The GitHub App private key cannot be read", e);
    }
  }

  /** A token that shows GitHub it speaks with the App, signed with RS256. */
  String token(Instant now) {
    String header = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";
    String claims =
        "{\"iat\":"
            + now.minus(CLOCK_DRIFT).getEpochSecond()
            + ",\"exp\":"
            + now.plus(LIFETIME).getEpochSecond()
            + ",\"iss\":\""
            + appId
            + "\"}";
    String signed =
        encoded(header.getBytes(StandardCharsets.UTF_8))
            + "."
            + encoded(claims.getBytes(StandardCharsets.UTF_8));
    try {
      Signature signature = Signature.getInstance("SHA256withRSA");
      signature.initSign(key);
      signature.update(signed.getBytes(StandardCharsets.US_ASCII));
      return signed + "." + encoded(signature.sign());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("The GitHub App token cannot be signed", e);
    }
  }

  private static String encoded(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /** The PKCS#8 form of a PKCS#1 key: version 0, the algorithm, the key as an octet string. */
  private static byte[] wrapped(byte[] pkcs1) {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    body.writeBytes(new byte[] {0x02, 0x01, 0x00});
    body.writeBytes(RSA_ALGORITHM);
    body.writeBytes(element(0x04, pkcs1));
    return element(0x30, body.toByteArray());
  }

  private static byte[] element(int tag, byte[] content) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(tag);
    int length = content.length;
    if (length < 0x80) {
      out.write(length);
    } else {
      int size = (Integer.SIZE - Integer.numberOfLeadingZeros(length) + 7) / 8;
      out.write(0x80 | size);
      for (int shift = (size - 1) * 8; shift >= 0; shift -= 8) {
        out.write(length >>> shift);
      }
    }
    out.writeBytes(content);
    return out.toByteArray();
  }
}
