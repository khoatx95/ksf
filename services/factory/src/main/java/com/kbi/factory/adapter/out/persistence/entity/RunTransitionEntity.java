package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_transition}; inserted once, never changed. */
@Entity
@Table(name = "run_transition")
@Immutable
public class RunTransitionEntity implements Persistable<RunTransitionKey> {

  @EmbeddedId private RunTransitionKey id;

  private String fromState;
  private String eventName;
  private String toState;
  private @Nullable String note;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunTransitionEntity() {
    this(new RunTransitionKey(new UUID(0, 0), 0), "", "", "", null, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public RunTransitionEntity(
      RunTransitionKey id,
      String fromState,
      String eventName,
      String toState,
      @Nullable String note,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.fromState = fromState;
    this.eventName = eventName;
    this.toState = toState;
    this.note = note;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
    this.createdBy = actor;
    this.updatedBy = actor;
  }

  @Override
  public RunTransitionKey getId() {
    return id;
  }

  /** Every instance is saved as a new row. */
  @Override
  public boolean isNew() {
    return true;
  }

  public String getFromState() {
    return fromState;
  }

  public String getEventName() {
    return eventName;
  }

  public String getToState() {
    return toState;
  }

  public @Nullable String getNote() {
    return note;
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
