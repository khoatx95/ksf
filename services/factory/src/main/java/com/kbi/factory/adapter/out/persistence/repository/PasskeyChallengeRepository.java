package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.PasskeyChallengeEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The challenge rows. */
public interface PasskeyChallengeRepository extends Repository<PasskeyChallengeEntity, UUID> {

  /** Inserts a challenge. */
  void save(PasskeyChallengeEntity challenge);

  /** The unexpired challenge of this person. */
  Optional<PasskeyChallengeEntity> findByIdAndHolderSubjectAndExpiresAtAfter(
      UUID id, String holderSubject, Instant now);

  /** Deletes the challenge; returns 1 for the one caller that removed it. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from PasskeyChallengeEntity c where c.id = :id")
  int deleteChallenge(@Param("id") UUID id);

  /** Deletes what expired by then. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("delete from PasskeyChallengeEntity c where c.expiresAt <= :now")
  int deleteExpired(@Param("now") Instant now);
}
