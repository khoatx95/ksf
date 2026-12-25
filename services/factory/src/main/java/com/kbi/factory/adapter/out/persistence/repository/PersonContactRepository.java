package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The addresses of signed-in people. */
public interface PersonContactRepository extends Repository<RunEntity, UUID> {

  /** Keeps the person's address; an unchanged one is not written again. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      nativeQuery = true,
      value =
          """
          insert into person_contact
            (holder_subject, email, created_at, updated_at, created_by, updated_by)
          values (:subject, :email, :at, :at, :subject, :subject)
          on conflict (holder_subject) do update
            set email = excluded.email, updated_at = excluded.updated_at,
                updated_by = excluded.updated_by
            where person_contact.email <> excluded.email
          """)
  int remember(
      @Param("subject") String subject, @Param("email") String email, @Param("at") Instant at);

  /** The addresses known for these people, in their subject order. */
  @Query(
      nativeQuery = true,
      value =
          "select email from person_contact where holder_subject in (:subjects)"
              + " order by holder_subject")
  List<String> emails(@Param("subjects") Collection<String> subjects, Limit limit);
}
