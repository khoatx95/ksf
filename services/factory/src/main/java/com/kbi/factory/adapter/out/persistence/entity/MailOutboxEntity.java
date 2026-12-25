package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Persistable;

/** A row of {@code mail_outbox}; its attempts change through queries. */
@Entity
@Table(name = "mail_outbox")
public class MailOutboxEntity implements Persistable<UUID> {

  @Id private UUID id;

  private String recipient;
  private String subject;
  private String bodyText;
  private int failedAttempts;
  private Instant dueAt;
  private @Nullable Instant sentAt;
  private Instant createdAt;
  private Instant updatedAt;
  private String createdBy;
  private String updatedBy;

  /** For JPA, which fills the fields after construction. */
  protected MailOutboxEntity() {
    this(new UUID(0, 0), "", "", "", 0, Instant.EPOCH, null, Instant.EPOCH, "");
  }

  /** A new row to insert. */
  public MailOutboxEntity(
      UUID id,
      String recipient,
      String subject,
      String bodyText,
      int failedAttempts,
      Instant dueAt,
      @Nullable Instant sentAt,
      Instant createdAt,
      String actor) {
    this.id = id;
    this.recipient = recipient;
    this.subject = subject;
    this.bodyText = bodyText;
    this.failedAttempts = failedAttempts;
    this.dueAt = dueAt;
    this.sentAt = sentAt;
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

  public String getRecipient() {
    return recipient;
  }

  public String getSubject() {
    return subject;
  }

  public String getBodyText() {
    return bodyText;
  }

  public int getFailedAttempts() {
    return failedAttempts;
  }

  public Instant getDueAt() {
    return dueAt;
  }

  public @Nullable Instant getSentAt() {
    return sentAt;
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
