package com.kbi.etl.application.port.in;

/** Queues the runs that are due. */
public interface PlanRunsUseCase {

  /** Answers schedules and completed dependencies, and frees the runs of lost workers. */
  void plan();
}
