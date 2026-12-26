package com.kbi.etl.bootstrap;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.bootstrap.properties.SecurityProperties;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Decoders of the provider's access tokens: RS256 tokens of the configured issuer and one audience
 * that carry an expiry and a usable subject.
 */
public final class TokenDecoders {

  private static final int KEY_CONNECT_TIMEOUT_MILLIS = 2000;
  private static final int KEY_READ_TIMEOUT_MILLIS = 3000;
  private static final int KEY_SET_MAX_BYTES = 64 * 1024;

  private TokenDecoders() {}

  /** A decoder of tokens for the audience that also pass the further validators. */
  public static JwtDecoder decoder(
      SecurityProperties properties, String audience, List<OAuth2TokenValidator<Jwt>> further)
      throws MalformedURLException {
    // Keys are cached and refetched when an unknown key ID appears; a slow provider cannot hang
    // a request (STD-REL-01).
    JWKSource<SecurityContext> keys =
        JWKSourceBuilder.create(
                URI.create(properties.jwkSetUri()).toURL(),
                new DefaultResourceRetriever(
                    KEY_CONNECT_TIMEOUT_MILLIS, KEY_READ_TIMEOUT_MILLIS, KEY_SET_MAX_BYTES))
            .build();
    List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
    validators.add(JwtValidators.createDefaultWithIssuer(properties.issuer()));
    validators.add(
        new JwtClaimValidator<List<String>>(
            JwtClaimNames.AUD, claimed -> claimed != null && claimed.contains(audience)));
    validators.add(new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull));
    validators.add(new JwtClaimValidator<String>(JwtClaimNames.SUB, TokenDecoders::usableSubject));
    validators.addAll(further);
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withJwkSource(keys).jwsAlgorithm(SignatureAlgorithm.RS256).build();
    decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
    return decoder;
  }

  private static boolean usableSubject(@Nullable String subject) {
    return subject != null && !subject.isBlank() && subject.length() <= Caller.MAX_SUBJECT_LENGTH;
  }
}
