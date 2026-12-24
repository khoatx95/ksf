package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.RegisterPasskeyCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.PasskeyRegistrationOptions;
import com.kbi.factory.application.model.result.VerifiedCredential;
import com.kbi.factory.application.port.in.ListPasskeysUseCase;
import com.kbi.factory.application.port.in.PurgeExpiredChallengesUseCase;
import com.kbi.factory.application.port.in.RegisterPasskeyUseCase;
import com.kbi.factory.application.port.in.RemovePasskeyUseCase;
import com.kbi.factory.application.port.in.StartPasskeyRegistrationUseCase;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.domain.exception.InvalidDecisionException;
import com.kbi.factory.domain.exception.PasskeyLimitException;
import com.kbi.factory.domain.exception.PasskeyNotFoundException;
import com.kbi.factory.domain.exception.PasskeyRefusedException;
import com.kbi.factory.domain.exception.ReauthenticationRequiredException;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import com.kbi.factory.domain.model.PasskeyId;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A person's passkeys. Adding and removing one needs a sign-in of the last five minutes, so a
 * stolen access token cannot register its own passkey and approve with it (PRD-006 FR-009,
 * DEC-021).
 */
public final class PasskeyService
    implements ListPasskeysUseCase,
        StartPasskeyRegistrationUseCase,
        RegisterPasskeyUseCase,
        RemovePasskeyUseCase,
        PurgeExpiredChallengesUseCase {

  private static final Duration RECENT_SIGN_IN = Duration.ofMinutes(5);

  private final PasskeyPorts ports;
  private final Clock clock;

  /** Wires the use cases to their ports. */
  public PasskeyService(PasskeyPorts ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public List<Passkey> list(Caller caller) {
    return ports.store().list(caller.subject());
  }

  @Override
  public PasskeyRegistrationOptions startRegistration(
      Caller caller, @Nullable Instant authenticatedAt) {
    Instant now = now();
    requireRecent(authenticatedAt, now);
    PasskeyChallenge challenge =
        PasskeyChallenge.issued(caller.subject(), null, ports.verifier().newChallenge(null), now);
    ports.store().save(challenge);
    return new PasskeyRegistrationOptions(
        challenge.id(),
        challenge.value(),
        ports.verifier().relyingPartyId(),
        userHandle(caller),
        ports.store().list(caller.subject()).stream().map(Passkey::credentialId).toList());
  }

  @Override
  public Passkey register(Caller caller, RegisterPasskeyCommand command) {
    Instant now = now();
    requireRecent(command.authenticatedAt(), now);
    String name = command.name().strip();
    if (name.isEmpty() || name.length() > Passkey.MAX_NAME_LENGTH) {
      throw new InvalidDecisionException("A passkey needs a name of 1 to 100 characters");
    }
    PasskeyChallenge challenge =
        ports
            .store()
            .consume(command.challengeId(), caller.subject(), now)
            .filter(found -> found.binding() == null)
            .orElseThrow(PasskeyRefusedException::new);
    VerifiedCredential verified =
        ports.verifier().verifyRegistration(challenge.value(), command.response());
    if (ports.store().list(caller.subject()).size() >= Passkey.MAX_PER_PERSON) {
      throw new PasskeyLimitException();
    }
    Passkey passkey =
        new Passkey(
            PasskeyId.random(),
            caller.subject(),
            name,
            verified.credentialId(),
            verified.publicKey(),
            verified.signCount(),
            now,
            null);
    ports.store().add(passkey);
    return passkey;
  }

  @Override
  public void remove(Caller caller, PasskeyId id, @Nullable Instant authenticatedAt) {
    Instant now = now();
    requireRecent(authenticatedAt, now);
    if (!ports.store().remove(caller.subject(), id, now)) {
      throw new PasskeyNotFoundException();
    }
  }

  @Override
  public int purgeChallenges() {
    return ports.store().deleteExpiredChallenges(now());
  }

  /** The same for one person each time, at most 64 bytes, and not their subject. */
  private Content userHandle(Caller caller) {
    Content subject = Content.wrap(caller.subject().getBytes(StandardCharsets.UTF_8));
    return Content.wrap(
        ports.digester().digest(subject).value().getBytes(StandardCharsets.US_ASCII));
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private static void requireRecent(@Nullable Instant authenticatedAt, Instant now) {
    if (authenticatedAt == null || authenticatedAt.isBefore(now.minus(RECENT_SIGN_IN))) {
      throw new ReauthenticationRequiredException();
    }
  }
}
