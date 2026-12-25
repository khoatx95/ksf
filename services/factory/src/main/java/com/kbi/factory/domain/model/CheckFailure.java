package com.kbi.factory.domain.model;

/**
 * One failure of a CI check on a commit the factory published (PRD-013 FR-004). The same failure
 * heard of twice has the same reference, so it counts once.
 *
 * @param runId the run whose code failed
 * @param projectId its project
 * @param commit the commit the check ran on
 * @param check the name of the check
 * @param reference what tells this failure from another of the same check, such as the ID of
 *     GitHub's check run
 * @param rerunAsked whether there is nothing left to ask for a rerun of it
 */
public record CheckFailure(
    RunId runId,
    ProjectId projectId,
    String commit,
    String check,
    String reference,
    boolean rerunAsked) {

  /** The longest name of a check that is kept. */
  public static final int CHECK_LENGTH = 255;

  /** The longest reference that is kept. */
  public static final int REFERENCE_LENGTH = 100;
}
