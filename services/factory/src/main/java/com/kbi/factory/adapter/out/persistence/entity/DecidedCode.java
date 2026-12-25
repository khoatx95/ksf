package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.util.UUID;

/** The columns of {@code code_decision} that say what was decided on. */
@Embeddable
public class DecidedCode {

  private UUID runId;
  private UUID projectId;
  private int codeVersionNumber;
  private String decision;
  private boolean designWrong;
  private String digestSha256;

  /** For JPA, which fills the fields after construction. */
  protected DecidedCode() {
    this(new UUID(0, 0), new UUID(0, 0), 0, "", false, "");
  }

  /** The decision on one code version of a run. */
  public DecidedCode(
      UUID runId,
      UUID projectId,
      int codeVersionNumber,
      String decision,
      boolean designWrong,
      String digestSha256) {
    this.runId = runId;
    this.projectId = projectId;
    this.codeVersionNumber = codeVersionNumber;
    this.decision = decision;
    this.designWrong = designWrong;
    this.digestSha256 = digestSha256;
  }

  public UUID getRunId() {
    return runId;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public int getCodeVersionNumber() {
    return codeVersionNumber;
  }

  public String getDecision() {
    return decision;
  }

  public boolean isDesignWrong() {
    return designWrong;
  }

  public String getDigestSha256() {
    return digestSha256;
  }
}
