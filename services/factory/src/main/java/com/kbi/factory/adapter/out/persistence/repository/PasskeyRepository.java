package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.PasskeyEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The passkey rows. */
public interface PasskeyRepository extends Repository<PasskeyEntity, UUID> {

  /** Inserts a new passkey. */
  void save(PasskeyEntity passkey);

  /** The passkeys of a person that were not removed, oldest first. */
  List<PasskeyEntity> findByHolderSubjectAndRemovedAtIsNullOrderByCreatedAt(
      String holderSubject, Limit limit);

  /** The passkey of a person with this credential, unless removed. */
  Optional<PasskeyEntity> findByHolderSubjectAndCredentialIdAndRemovedAtIsNull(
      String holderSubject, byte[] credentialId);

  /** Whether any row has this credential. */
  boolean existsByCredentialId(byte[] credentialId);

  /** Marks a passkey of a person as removed; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update PasskeyEntity p set p.removedAt = :at, p.updatedAt = :at, p.updatedBy = :holder
      where p.id = :id and p.holderSubject = :holder and p.removedAt is null
      """)
  int remove(@Param("id") UUID id, @Param("holder") String holder, @Param("at") Instant at);

  /** Records a use. The counter never goes back. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update PasskeyEntity p
      set p.signCount = :signCount, p.lastUsedAt = :at, p.updatedAt = :at
      where p.id = :id and p.signCount <= :signCount
      """)
  void used(@Param("id") UUID id, @Param("signCount") long signCount, @Param("at") Instant at);
}
