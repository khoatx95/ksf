package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.CodeUploadPartEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeUploadPartKey;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The parts of the incomplete uploads. */
public interface CodeUploadPartRepository
    extends Repository<CodeUploadPartEntity, CodeUploadPartKey> {

  /** Inserts the part unless the upload has one under its number. */
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          """
          insert into code_upload_part
            (run_id, part_number, part_text, byte_count, created_at, updated_at, created_by,
             updated_by)
          values (:runId, :number, :data, :bytes, :at, :at, :actor, :actor)
          on conflict (run_id, part_number) do nothing
          """)
  void insertIfNew(
      @Param("runId") UUID runId,
      @Param("number") int number,
      @Param("data") String data,
      @Param("bytes") int bytes,
      @Param("at") Instant at,
      @Param("actor") String actor);

  /** The part with this key. */
  Optional<CodeUploadPartEntity> findById(CodeUploadPartKey id);

  /** The parts of a run's upload, in order. */
  @Query(
      "select p.partText from CodeUploadPartEntity p where p.id.runId = :runId"
          + " order by p.id.partNumber")
  List<String> texts(@Param("runId") UUID runId, Limit limit);

  /** The numbers of the parts of a run's upload. */
  @Query("select p.id.partNumber from CodeUploadPartEntity p where p.id.runId = :runId")
  List<Integer> numbers(@Param("runId") UUID runId, Limit limit);

  /** The size of those parts together. */
  @Query(
      "select coalesce(sum(p.byteCount), 0) from CodeUploadPartEntity p where p.id.runId = :runId")
  long bytes(@Param("runId") UUID runId);
}
