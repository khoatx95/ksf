package com.kbi.factory.adapter.out.webauthn;

import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.command.PasskeyRegistrationResponse;
import com.kbi.factory.application.model.result.VerifiedCredential;
import com.kbi.factory.application.port.out.PasskeyVerifier;
import com.kbi.factory.domain.exception.PasskeyRefusedException;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.Passkey;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Verifies passkeys with WebAuthn4J for the one origin of the console. Attestation is not asked
 * for: any authenticator of a signed-in person is accepted. A confirmation needs user verification,
 * and a signature counter that goes back is refused.
 */
public final class WebAuthnPasskeyVerifier implements PasskeyVerifier {

  private static final int NONCE_BYTES = 16;
  private static final int CHALLENGE_BYTES = 32;

  /** ES256 and RS256, which the console asks for. */
  private static final List<PublicKeyCredentialParameters> ALGORITHMS =
      List.of(
          new PublicKeyCredentialParameters(
              PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256),
          new PublicKeyCredentialParameters(
              PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.RS256));

  private final ObjectConverter converter = new ObjectConverter();
  private final WebAuthnManager manager = WebAuthnManager.createNonStrictWebAuthnManager(converter);
  private final AttestedCredentialDataConverter credentials =
      new AttestedCredentialDataConverter(converter);
  private final SecureRandom random = new SecureRandom();
  private final Origin origin;
  private final String relyingPartyId;

  /** Accepts passkeys used at the console's address. */
  public WebAuthnPasskeyVerifier(URI consoleUrl) {
    String port = consoleUrl.getPort() < 0 ? "" : ":" + consoleUrl.getPort();
    this.relyingPartyId = Objects.requireNonNull(consoleUrl.getHost(), "console host");
    this.origin = new Origin(consoleUrl.getScheme() + "://" + relyingPartyId + port);
  }

  @Override
  public String relyingPartyId() {
    return relyingPartyId;
  }

  /** With a binding: a random nonce followed by the SHA-256 digest of nonce and binding. */
  @Override
  public Content newChallenge(@Nullable DecisionBinding binding) {
    if (binding == null) {
      return Content.wrap(randomBytes(CHALLENGE_BYTES));
    }
    byte[] nonce = randomBytes(NONCE_BYTES);
    MessageDigest digest = sha256();
    digest.update(nonce);
    byte[] bound = digest.digest(binding.canonical().getBytes(StandardCharsets.UTF_8));
    byte[] challenge = new byte[NONCE_BYTES + bound.length];
    System.arraycopy(nonce, 0, challenge, 0, NONCE_BYTES);
    System.arraycopy(bound, 0, challenge, NONCE_BYTES, bound.length);
    return Content.wrap(challenge);
  }

  @Override
  public VerifiedCredential verifyRegistration(
      Content challenge, PasskeyRegistrationResponse response) {
    try {
      RegistrationData data =
          manager.verify(
              new RegistrationRequest(
                  response.attestationObject().toByteArray(),
                  response.clientDataJson().toByteArray()),
              new RegistrationParameters(server(challenge), ALGORITHMS, true, true));
      var authenticator =
          Objects.requireNonNull(data.getAttestationObject()).getAuthenticatorData();
      AttestedCredentialData credential =
          Objects.requireNonNull(authenticator.getAttestedCredentialData());
      Content id = Content.wrap(credential.getCredentialId().clone());
      if (!id.equals(response.credentialId())) {
        throw new PasskeyRefusedException();
      }
      return new VerifiedCredential(
          id, Content.wrap(credentials.convert(credential)), authenticator.getSignCount());
    } catch (PasskeyRefusedException e) {
      throw e;
    } catch (RuntimeException e) {
      // Whatever a malformed answer makes the library throw, the passkey is not accepted.
      throw new PasskeyRefusedException(e);
    }
  }

  @Override
  public long verifyAssertion(Content challenge, Passkey passkey, PasskeyAssertion assertion) {
    try {
      AttestedCredentialData credential = credentials.convert(passkey.publicKey().toByteArray());
      AuthenticationData data =
          manager.verify(
              new AuthenticationRequest(
                  assertion.credentialId().toByteArray(),
                  assertion.authenticatorData().toByteArray(),
                  assertion.clientDataJson().toByteArray(),
                  assertion.signature().toByteArray()),
              new AuthenticationParameters(
                  server(challenge),
                  new CredentialRecordImpl(
                      null,
                      null,
                      null,
                      null,
                      passkey.signCount(),
                      credential,
                      null,
                      null,
                      null,
                      null),
                  List.of(passkey.credentialId().toByteArray()),
                  true,
                  true));
      return Objects.requireNonNull(data.getAuthenticatorData()).getSignCount();
    } catch (RuntimeException e) {
      throw new PasskeyRefusedException(e);
    }
  }

  private ServerProperty server(Content challenge) {
    return new ServerProperty(
        origin, relyingPartyId, new DefaultChallenge(challenge.toByteArray()));
  }

  private byte[] randomBytes(int length) {
    byte[] bytes = new byte[length];
    random.nextBytes(bytes);
    return bytes;
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
