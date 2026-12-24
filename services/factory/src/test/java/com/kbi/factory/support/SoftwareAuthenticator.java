package com.kbi.factory.support;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A passkey authenticator in software: it answers a registration and an assertion as a browser
 * sends them, with an ES256 key and no attestation. A test changes its fields to answer wrongly.
 */
public final class SoftwareAuthenticator {

  private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
  private static final int USER_PRESENT = 0x01;
  private static final int USER_VERIFIED = 0x04;
  private static final int WITH_CREDENTIAL = 0x40;

  private final KeyPair keys;
  private final byte[] credentialId = new byte[32];

  /** The origin the browser reports. */
  public String origin;

  /** The relying party the authenticator is used for. */
  public String relyingPartyId = "localhost";

  /** Whether the person proved who they are to the authenticator. */
  public boolean verifiesUser = true;

  /** The use counter of the next answer. */
  public int counter = 1;

  /** A new authenticator with its own key, used from the origin. */
  public SoftwareAuthenticator(String origin) {
    this.origin = origin;
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
      generator.initialize(new ECGenParameterSpec("secp256r1"));
      keys = generator.generateKeyPair();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
    new SecureRandom().nextBytes(credentialId);
  }

  /** The credential's identifier in base64url. */
  public String credentialId() {
    return BASE64.encodeToString(credentialId);
  }

  /** The body fields of a registration that answers the challenge. */
  public Map<String, Object> register(String challenge) {
    ByteArrayOutputStream data = authenticatorData(WITH_CREDENTIAL);
    data.writeBytes(new byte[16]);
    data.write(0);
    data.write(credentialId.length);
    data.writeBytes(credentialId);
    data.writeBytes(coseKey());
    ByteArrayOutputStream attestation = new ByteArrayOutputStream();
    head(attestation, 5, 3);
    text(attestation, "fmt");
    text(attestation, "none");
    text(attestation, "attStmt");
    head(attestation, 5, 0);
    text(attestation, "authData");
    bytes(attestation, data.toByteArray());
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("credentialId", credentialId());
    answer.put("clientDataJson", BASE64.encodeToString(clientData("webauthn.create", challenge)));
    answer.put("attestationObject", BASE64.encodeToString(attestation.toByteArray()));
    return answer;
  }

  /** The assertion that signs the challenge. */
  public Map<String, Object> sign(String challenge) {
    byte[] data = authenticatorData(0).toByteArray();
    byte[] client = clientData("webauthn.get", challenge);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("credentialId", credentialId());
    answer.put("clientDataJson", BASE64.encodeToString(client));
    answer.put("authenticatorData", BASE64.encodeToString(data));
    try {
      Signature signature = Signature.getInstance("SHA256withECDSA");
      signature.initSign(keys.getPrivate());
      signature.update(data);
      signature.update(sha256(client));
      answer.put("signature", BASE64.encodeToString(signature.sign()));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
    return answer;
  }

  private byte[] clientData(String type, String challenge) {
    return ("{\"type\":\""
            + type
            + "\",\"challenge\":\""
            + challenge
            + "\",\"origin\":\""
            + origin
            + "\",\"crossOrigin\":false}")
        .getBytes(StandardCharsets.UTF_8);
  }

  private ByteArrayOutputStream authenticatorData(int extraFlags) {
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    data.writeBytes(sha256(relyingPartyId.getBytes(StandardCharsets.UTF_8)));
    data.write(USER_PRESENT | (verifiesUser ? USER_VERIFIED : 0) | extraFlags);
    data.writeBytes(ByteBuffer.allocate(4).putInt(counter++).array());
    return data;
  }

  /** The public key as a COSE_Key: EC2, ES256, P-256, x, y. */
  private byte[] coseKey() {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    head(out, 5, 5);
    head(out, 0, 1);
    head(out, 0, 2);
    head(out, 0, 3);
    head(out, 1, 6);
    head(out, 1, 0);
    head(out, 0, 1);
    head(out, 1, 1);
    ECPublicKey key = (ECPublicKey) keys.getPublic();
    bytes(out, coordinate(key.getW().getAffineX()));
    head(out, 1, 2);
    bytes(out, coordinate(key.getW().getAffineY()));
    return out.toByteArray();
  }

  private static byte[] coordinate(BigInteger value) {
    byte[] raw = value.toByteArray();
    byte[] fixed = new byte[32];
    int length = Math.min(raw.length, 32);
    System.arraycopy(raw, raw.length - length, fixed, 32 - length, length);
    return Arrays.copyOf(fixed, 32);
  }

  /** A CBOR item head: major type and argument below 65536. */
  private static void head(ByteArrayOutputStream out, int major, int argument) {
    if (argument < 24) {
      out.write(major << 5 | argument);
    } else if (argument < 256) {
      out.write(major << 5 | 24);
      out.write(argument);
    } else {
      out.write(major << 5 | 25);
      out.write(argument >> 8);
      out.write(argument);
    }
  }

  private static void text(ByteArrayOutputStream out, String text) {
    byte[] raw = text.getBytes(StandardCharsets.UTF_8);
    head(out, 3, raw.length);
    out.writeBytes(raw);
  }

  private static void bytes(ByteArrayOutputStream out, byte[] raw) {
    head(out, 2, raw.length);
    out.writeBytes(raw);
  }

  private static byte[] sha256(byte[] input) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(input);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
