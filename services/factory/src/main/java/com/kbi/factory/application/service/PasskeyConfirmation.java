package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.domain.exception.PasskeyRefusedException;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import java.time.Instant;
import java.util.UUID;

/** Checks that the caller's passkey signed exactly this decision; the challenge is used up. */
final class PasskeyConfirmation {

  private PasskeyConfirmation() {}

  /** The passkey that signed. */
  static Passkey verify(
      PasskeyPorts passkeys,
      Caller caller,
      DecisionBinding binding,
      UUID challengeId,
      PasskeyAssertion assertion,
      Instant now) {
    PasskeyChallenge challenge =
        passkeys
            .store()
            .consume(challengeId, caller.subject(), now)
            .filter(found -> binding.equals(found.binding()))
            .orElseThrow(PasskeyRefusedException::new);
    Passkey passkey =
        passkeys
            .store()
            .find(caller.subject(), assertion.credentialId())
            .orElseThrow(PasskeyRefusedException::new);
    long signCount = passkeys.verifier().verifyAssertion(challenge.value(), passkey, assertion);
    passkeys.store().used(passkey.id(), signCount, now);
    return passkey;
  }
}
