package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_reminder}; inserted once, never changed. */
@Entity
@Table(name = "run_reminder")
@Immutable
public class RunReminderEntity implements Persistable<UUID> {

  @Id private UUID id;

  @Embedded private RemindedRun reminded;
  private int reminderNumber;
  private Instant waitingSince;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunReminderEntity() {
    this(new UUID(0, 0), new RemindedRun(), 0, Instant.EPOCH, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public RunReminderEntity(
      UUID id,
      RemindedRun reminded,
      int reminderNumber,
      Instant waitingSince,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.reminded = reminded;
    this.reminderNumber = reminderNumber;
    this.waitingSince = waitingSince;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public UUID getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public int getReminderNumber() {
    return reminderNumber;
  }

  public RemindedRun getReminded() {
    return reminded;
  }

  public Instant getWaitingSince() {
    return waitingSince;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public String getCreatedBy() {
    return createdBy;
  }

  public String getUpdatedBy() {
    return updatedBy;
  }
}
