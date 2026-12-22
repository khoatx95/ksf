package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.ArtifactEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The artifact rows. The service's database role can change only the retention columns. */
public interface ArtifactRepository extends Repository<ArtifactEntity, UUID> {

  /** Inserts a new artifact. */
  void save(ArtifactEntity artifact);

  /** The artifact with this ID in this project. */
  Optional<ArtifactEntity> findByIdAndProjectId(UUID id, UUID projectId);

  /** Changes the retention only if the artifact still has the expected version. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update ArtifactEntity a
      set a.retention.supersededAt = :superseded, a.retention.namedByApproval = :named, a.retention.expiresAt = :expires,
          a.rowVersion = a.rowVersion + 1, a.updatedAt = :at, a.updatedBy = :actor
      where a.id = :id and a.rowVersion = :expected and a.retention.expiredAt is null
      """)
  int updateIfUnchanged(
      @Param("id") UUID id,
      @Param("expected") long expected,
      @Param("superseded") @Nullable Instant supersededAt,
      @Param("named") boolean namedByApproval,
      @Param("expires") @Nullable Instant expiresAt,
      @Param("at") Instant at,
      @Param("actor") String actor);

  /** The artifacts that expired and still have content, the longest expired first. */
  @Query(
      """
      select a from ArtifactEntity a
      where a.retention.contentDeletedAt is null and a.retention.expiresAt <= :now
      order by a.retention.expiresAt, a.id
      """)
  List<ArtifactEntity> findDue(@Param("now") Instant now, Limit limit);

  /** Marks a due artifact expired; a new version makes a change based on the old one fail. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update ArtifactEntity a
      set a.retention.expiredAt = coalesce(a.retention.expiredAt, :now), a.rowVersion = a.rowVersion + 1,
          a.updatedAt = :now, a.updatedBy = :actor
      where a.id = :id and a.retention.contentDeletedAt is null and a.retention.expiresAt <= :now
      """)
  int claimExpired(@Param("id") UUID id, @Param("now") Instant now, @Param("actor") String actor);

  /** Records that the content is gone, once. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update ArtifactEntity a
      set a.retention.contentDeletedAt = :now, a.rowVersion = a.rowVersion + 1, a.updatedAt = :now,
          a.updatedBy = :actor
      where a.id = :id and a.retention.contentDeletedAt is null
      """)
  int recordContentDeleted(
      @Param("id") UUID id, @Param("now") Instant now, @Param("actor") String actor);
}
