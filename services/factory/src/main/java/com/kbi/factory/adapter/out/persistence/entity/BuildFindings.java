package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;

/** The result columns of {@code code_build}: what the build reported, one item to a line. */
@Embeddable
public class BuildFindings {

  private String errors;
  private String missingLibraries;
  private String buildLog;

  /** For JPA, which fills the fields after construction. */
  protected BuildFindings() {
    this("", "", "");
  }

  /** The findings of a build, none of them when it has not ended. */
  public BuildFindings(String errors, String missingLibraries, String buildLog) {
    this.errors = errors;
    this.missingLibraries = missingLibraries;
    this.buildLog = buildLog;
  }

  public String getErrors() {
    return errors;
  }

  public String getMissingLibraries() {
    return missingLibraries;
  }

  public String getBuildLog() {
    return buildLog;
  }
}
