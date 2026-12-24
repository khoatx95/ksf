package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.util.UUID;

/** The columns of {@code run_decision} that say what was decided on. */
@Embeddable
public class DecidedContent {

  private UUID runId;
  private UUID projectId;
  private int designVersionNumber;
  private String decision;
  private String digestSha256;

  /** For JPA, which fills the fields after construction. */
  protected DecidedContent() {
    this(new UUID(0, 0), new UUID(0, 0), 0, "", "");
  }

  /** The decision on one design version of a run. */
  public DecidedContent(
      UUID runId, UUID projectId, int designVersionNumber, String decision, String digestSha256) {
    this.runId = runId;
    this.projectId = projectId;
    this.designVersionNumber = designVersionNumber;
    this.decision = decision;
    this.digestSha256 = digestSha256;
  }

  public UUID getRunId() {
    return runId;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public int getDesignVersionNumber() {
    return designVersionNumber;
  }

  public String getDecision() {
    return decision;
  }

  public String getDigestSha256() {
    return digestSha256;
  }
}
