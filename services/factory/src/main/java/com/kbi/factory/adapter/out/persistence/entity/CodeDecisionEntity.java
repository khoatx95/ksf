package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/** A row of {@code code_decision}; inserted once, never changed. */
@Entity
@Table(name = "code_decision")
@Immutable
public class CodeDecisionEntity implements Persistable<UUID> {

  @Id private UUID id;

  @Embedded private DecidedCode decided;
  private String approverSubject;
  private boolean completesApproval;
  @Embedded private SignatureEvidence evidence;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected CodeDecisionEntity() {
    this(new UUID(0, 0), new DecidedCode(), "", false, new SignatureEvidence(), Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public CodeDecisionEntity(
      UUID id,
      DecidedCode decided,
      String approverSubject,
      boolean completesApproval,
      SignatureEvidence evidence,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.decided = decided;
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

  public DecidedCode getDecided() {
    return decided;
  }

  public String getApproverSubject() {
    return approverSubject;
  }

  public boolean isCompletesApproval() {
    return completesApproval;
  }

  public SignatureEvidence getEvidence() {
    return evidence;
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
