package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.SandboxRunnerEntity;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** When the sandbox runner last asked for work. */
public interface SandboxRunnerRepository extends Repository<SandboxRunnerEntity, Integer> {

  /** The one row; empty while the runner never asked. */
  Optional<SandboxRunnerEntity> findById(Integer id);

  /** Writes when the runner asked. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          insert into sandbox_runner (id, seen_at, created_at, updated_at, created_by, updated_by)
          values (1, :now, :now, :now, :actor, :actor)
          on conflict (id) do update
          set seen_at = :now, updated_at = :now, updated_by = :actor
          """,
      nativeQuery = true)
  void seen(@Param("now") Instant now, @Param("actor") String actor);
}
