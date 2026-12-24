package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import com.kbi.factory.domain.model.PasskeyId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores passkeys and the challenges they sign. */
public interface PasskeyStore {

  /** The passkeys of the person that were not removed, oldest first. */
  List<Passkey> list(String subject);

  /** The passkey of the person with this credential, unless it was removed. */
  Optional<Passkey> find(String subject, Content credentialId);

  /** Saves a passkey; fails with a limit error when its credential is stored already. */
  void add(Passkey passkey);

  /** Marks the passkey as removed; returns false when the person has no such passkey. */
  boolean remove(String subject, PasskeyId id, Instant at);

  /** Records a use of the passkey with the authenticator's new counter. */
  void used(PasskeyId id, long signCount, Instant at);

  /** Saves a challenge. */
  void save(PasskeyChallenge challenge);

  /**
   * Takes the challenge of this person away, so it is accepted once; empty when there is none or it
   * expired.
   */
  Optional<PasskeyChallenge> consume(UUID id, String subject, Instant now);

  /** Deletes challenges that expired; returns how many. */
  int deleteExpiredChallenges(Instant now);
}
