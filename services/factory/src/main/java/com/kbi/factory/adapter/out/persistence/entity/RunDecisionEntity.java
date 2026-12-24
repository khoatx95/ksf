package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code run_decision}; inserted once, never changed. */
@Entity
@Table(name = "run_decision")
@Immutable
public class RunDecisionEntity implements Persistable<UUID> {

  @Id private UUID id;

  @Embedded private DecidedContent content;
  private String approverSubject;
  private boolean completesApproval;
  @Embedded private SignatureEvidence evidence;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected RunDecisionEntity() {
    this(
        new UUID(0, 0),
        new DecidedContent(),
        "",
        false,
        new SignatureEvidence(),
        Instant.EPOCH,
        "");
  }

  /** A new row to insert. */
  public RunDecisionEntity(
      UUID id,
      DecidedContent content,
      String approverSubject,
      boolean completesApproval,
      SignatureEvidence evidence,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.content = content;
    this.approverSubject = approverSubject;
    this.completesApproval = completesApproval;
    this.evidence = evidence;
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

  public String getApproverSubject() {
    return approverSubject;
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

  public DecidedContent getContent() {
    return content;
  }

  public boolean isCompletesApproval() {
    return completesApproval;
  }

  public SignatureEvidence getEvidence() {
    return evidence;
  }
}
