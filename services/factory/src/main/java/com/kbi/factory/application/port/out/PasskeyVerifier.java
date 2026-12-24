package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.command.PasskeyRegistrationResponse;
import com.kbi.factory.application.model.result.VerifiedCredential;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.Passkey;
import org.jspecify.annotations.Nullable;

/** The WebAuthn relying party of the factory. */
public interface PasskeyVerifier {

  /** The relying party ID passkeys are bound to. */
  String relyingPartyId();

  /** A new unpredictable challenge; with a binding, one that carries a digest of it. */
  Content newChallenge(@Nullable DecisionBinding binding);

  /** Checks a registration against its challenge; fails with a refusal. */
  VerifiedCredential verifyRegistration(Content challenge, PasskeyRegistrationResponse response);

  /**
   * Checks that the passkey signed the challenge with its user verified; returns the
   * authenticator's counter; fails with a refusal.
   */
  long verifyAssertion(Content challenge, Passkey passkey, PasskeyAssertion assertion);
}
