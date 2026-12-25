package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.util.UUID;

/** The columns of {@code run_reminder} that say which wait of which run it is about. */
@Embeddable
public class RemindedRun {

  private UUID runId;
  private UUID projectId;
  private int runNumber;
  private long runVersion;
  private String runState;

  /** For JPA, which fills the fields after construction. */
  protected RemindedRun() {
    this(new UUID(0, 0), new UUID(0, 0), 0, 0, "");
  }

  /** A run as it waited. */
  public RemindedRun(UUID runId, UUID projectId, int runNumber, long runVersion, String runState) {
    this.runId = runId;
    this.projectId = projectId;
    this.runNumber = runNumber;
    this.runVersion = runVersion;
    this.runState = runState;
  }

  public UUID getRunId() {
    return runId;
  }

  public UUID getProjectId() {
    return projectId;
  }

  public int getRunNumber() {
    return runNumber;
  }

  public long getRunVersion() {
    return runVersion;
  }

  public String getRunState() {
    return runState;
  }
}
