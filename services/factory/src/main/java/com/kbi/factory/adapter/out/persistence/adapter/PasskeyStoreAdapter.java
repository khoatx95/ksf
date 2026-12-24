package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.PasskeyChallengeEntity;
import com.kbi.factory.adapter.out.persistence.entity.PasskeyEntity;
import com.kbi.factory.adapter.out.persistence.mapping.PasskeyMapper;
import com.kbi.factory.adapter.out.persistence.repository.PasskeyChallengeRepository;
import com.kbi.factory.adapter.out.persistence.repository.PasskeyRepository;
import com.kbi.factory.application.port.out.PasskeyStore;
import com.kbi.factory.domain.exception.PasskeyLimitException;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import com.kbi.factory.domain.model.PasskeyId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Stores passkeys and challenges in PostgreSQL. */
public final class PasskeyStoreAdapter implements PasskeyStore {

  /** More than a person may have: the query stays bounded. */
  private static final Limit MOST = Limit.of(100);

  private final PasskeyRepository passkeys;
  private final PasskeyChallengeRepository challenges;
  private final TransactionOperations transactions;

  /** Stores through the repositories. */
  public PasskeyStoreAdapter(
      PasskeyRepository passkeys,
      PasskeyChallengeRepository challenges,
      TransactionOperations transactions) {
    this.passkeys = passkeys;
    this.challenges = challenges;
    this.transactions = transactions;
  }

  @Override
  public List<Passkey> list(String subject) {
    return passkeys.findByHolderSubjectAndRemovedAtIsNullOrderByCreatedAt(subject, MOST).stream()
        .map(PasskeyMapper::toPasskey)
        .toList();
  }

  @Override
  public Optional<Passkey> find(String subject, Content credentialId) {
    return passkeys
        .findByHolderSubjectAndCredentialIdAndRemovedAtIsNull(subject, credentialId.toByteArray())
        .map(PasskeyMapper::toPasskey);
  }

  @Override
  public void add(Passkey passkey) {
    try {
      transactions.executeWithoutResult(status -> {
        if (passkeys.existsByCredentialId(passkey.credentialId().toByteArray())) {
          throw new PasskeyLimitException();
        }
        passkeys.save(
            new PasskeyEntity(
                passkey.id().value(),
                passkey.subject(),
                passkey.name(),
                passkey.credentialId().toByteArray(),
                passkey.publicKey().toByteArray(),
                passkey.signCount(),
                passkey.createdAt(),
                passkey.subject()));
      });
    } catch (DataIntegrityViolationException e) {
      // The same credential, registered at the same moment.
      throw new PasskeyLimitException(e);
    }
  }

  @Override
  public boolean remove(String subject, PasskeyId id, Instant at) {
    return Objects.requireNonNull(
            transactions.execute(status -> passkeys.remove(id.value(), subject, at)))
        == 1;
  }

  @Override
  public void used(PasskeyId id, long signCount, Instant at) {
    transactions.executeWithoutResult(status -> passkeys.used(id.value(), signCount, at));
  }

  @Override
  public void save(PasskeyChallenge challenge) {
    var binding = challenge.binding();
    PasskeyChallengeEntity row =
        new PasskeyChallengeEntity(
            challenge.id(),
            challenge.subject(),
            challenge.value().toByteArray(),
            binding == null ? null : binding.runId().value(),
            binding == null ? null : binding.decision().name(),
            binding == null ? null : binding.digest().value(),
            challenge.expiresAt(),
            challenge.createdAt(),
            challenge.subject());
    transactions.executeWithoutResult(status -> challenges.save(row));
  }

  @Override
  public Optional<PasskeyChallenge> consume(UUID id, String subject, Instant now) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          Optional<PasskeyChallenge> found =
              challenges
                  .findByIdAndHolderSubjectAndExpiresAtAfter(id, subject, now)
                  .map(PasskeyMapper::toChallenge);
          // Of two requests with the same challenge, one deletes it and the other finds it gone.
          return found.filter(challenge -> challenges.deleteChallenge(id) == 1);
        }));
  }

  @Override
  public int deleteExpiredChallenges(Instant now) {
    return Objects.requireNonNull(transactions.execute(status -> challenges.deleteExpired(now)));
  }
}
