package com.kbi.factory.application.port.in;

/** Runs the factory steps that are due (PRD-003 FR-003, FR-004). */
public interface RunDueJobsUseCase {

  /** Takes and runs one due job after another until none is left; returns how many it took. */
  int runDueJobs();
}
