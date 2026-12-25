package com.kbi.factory.adapter.out.persistence.repository;

import com.kbi.factory.adapter.out.persistence.entity.RunReminderEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The reminders; inserted and read only. */
public interface RunReminderRepository extends Repository<RunReminderEntity, UUID> {

  /** Inserts a reminder. */
  void save(RunReminderEntity reminder);

  /** How many reminders this wait of the run has. */
  @Query(
      """
      select count(m) from RunReminderEntity m
      where m.reminded.runId = :runId and m.reminded.runVersion = :runVersion
      """)
  int countOfWait(@Param("runId") UUID runId, @Param("runVersion") long runVersion);

  /** Whether this wait already has the reminder with the number. */
  @Query(
      """
      select count(m) > 0 from RunReminderEntity m
      where m.reminded.runId = :runId and m.reminded.runVersion = :runVersion
        and m.reminderNumber = :number
      """)
  boolean has(
      @Param("runId") UUID runId,
      @Param("runVersion") long runVersion,
      @Param("number") int reminderNumber);

  /**
   * The latest reminder of each run that still waits and that the person can act on, newest first.
   */
  @Query(
      """
      select m from RunReminderEntity m, RunEntity r
      where r.id = m.reminded.runId and r.rowVersion = m.reminded.runVersion
        and m.reminderNumber = (select max(n.reminderNumber) from RunReminderEntity n
                                where n.reminded.runId = m.reminded.runId
                                  and n.reminded.runVersion = m.reminded.runVersion)
        and exists (select 1 from ProjectMemberEntity p
                    where p.id.projectId = m.reminded.projectId and p.id.memberSubject = :subject
                      and (r.runState = 'PAUSED' or p.id.memberRole = 'APPROVER'))
      order by m.createdAt desc, m.id
      """)
  List<RunReminderEntity> open(@Param("subject") String subject, Limit limit);
}
