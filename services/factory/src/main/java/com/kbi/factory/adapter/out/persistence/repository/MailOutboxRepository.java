package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.MailOutboxEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The outbox; a mail is taken with one conditional update, so no two workers send it at once. */
public interface MailOutboxRepository extends Repository<MailOutboxEntity, UUID> {

  /** Inserts a mail. */
  void save(MailOutboxEntity mail);

  /** Mails that are due and not sent, the longest waiting first. */
  @Query(
      """
      select m from MailOutboxEntity m
      where m.sentAt is null and m.dueAt <= :now
      order by m.dueAt, m.id
      """)
  List<MailOutboxEntity> findDue(@Param("now") Instant now, Limit limit);

  /** Takes the mail if it is still due; returns the rows changed. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update MailOutboxEntity m
      set m.dueAt = :until, m.updatedAt = :now
      where m.id = :id and m.sentAt is null and m.dueAt <= :now
      """)
  int claim(@Param("id") UUID id, @Param("now") Instant now, @Param("until") Instant until);

  /** Records that the mail server took the mail. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update MailOutboxEntity m set m.sentAt = :at, m.updatedAt = :at where m.id = :id")
  int sent(@Param("id") UUID id, @Param("at") Instant at);

  /** Records a failed attempt and when the next one is due. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update MailOutboxEntity m
      set m.failedAttempts = m.failedAttempts + 1, m.dueAt = :again, m.updatedAt = :at
      where m.id = :id
      """)
  int failed(@Param("id") UUID id, @Param("at") Instant at, @Param("again") Instant again);
}
