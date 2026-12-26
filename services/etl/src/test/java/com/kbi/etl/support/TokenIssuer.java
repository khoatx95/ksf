package com.kbi.etl.support;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.springframework.test.context.DynamicPropertyRegistry;

/** A stand-in identity provider: real RS256 tokens and the key set that verifies them. */
public final class TokenIssuer {

  public static final String ISSUER = "https://sso.test/realms/factory";
  public static final String AUDIENCE = "etl-api";

  private static final TokenIssuer SHARED = new TokenIssuer();

  private final RSAKey key = newKey("test-key");
  private final HttpServer server;

  private TokenIssuer() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    byte[] keys = new JWKSet(key.toPublicJWK()).toString().getBytes(UTF_8);
    server.createContext(
        "/keys",
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, keys.length);
          try (var body = exchange.getResponseBody()) {
            body.write(keys);
          }
        });
    server.start();
  }

  /** The issuer shared by the tests of one JVM. */
  public static TokenIssuer shared() {
    return SHARED;
  }

  /** Points the application at this issuer. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.security.issuer", () -> ISSUER);
    registry.add("etl.security.audience", () -> AUDIENCE);
    registry.add(
        "etl.security.jwk-set-uri",
        () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/keys");
  }

  /** Valid claims of a person; a test changes what it needs to. */
  public static JWTClaimsSet.Builder claims(String subject) {
    Instant now = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(ISSUER)
        .audience(AUDIENCE)
        .subject(subject)
        .claim("resource_access", Map.of(AUDIENCE, Map.of("roles", List.of("reader"))))
        .issueTime(Date.from(now))
        .expirationTime(Date.from(now.plusSeconds(300)));
  }

  /** A valid token of a reader. */
  public String token(String subject) {
    return sign(claims(subject).build());
  }

  /** A valid token with the roles, such as {@code administrator}. */
  public String token(String subject, String... roles) {
    return sign(
        claims(subject)
            .claim("resource_access", Map.of(AUDIENCE, Map.of("roles", List.of(roles))))
            .build());
  }

  /** Signs the claims. */
  public String sign(JWTClaimsSet claims) {
    return sign(claims, key, JWSAlgorithm.RS256);
  }

  /** Signs the claims. */
  public String sign(JWTClaimsSet claims, RSAKey signingKey, JWSAlgorithm algorithm) {
    try {
      SignedJWT token =
          new SignedJWT(
              new JWSHeader.Builder(algorithm).keyID(signingKey.getKeyID()).build(), claims);
      token.sign(new RSASSASigner(signingKey));
      return token.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Signed with a shared secret, as identity providers sign their refresh tokens. */
  public static String signedWithSecret(JWTClaimsSet claims) {
    byte[] secret = new byte[64];
    new SecureRandom().nextBytes(secret);
    try {
      SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), claims);
      token.sign(new MACSigner(secret));
      return token.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The issuer's signing key, to sign with another algorithm. */
  public RSAKey key() {
    return key;
  }

  /** A new RSA signing key. */
  public static RSAKey newKey(String keyId) {
    try {
      return new RSAKeyGenerator(2048).keyID(keyId).generate();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }
}
