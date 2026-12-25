package com.kbi.factory.domain.model;

/** A step the factory itself runs, as a job, while a run is {@code FACTORY_RUNNING}. */
public enum FactoryStep {
  /** Checks what the agent submitted; a person then decides. */
  CHECK_SUBMISSION,
  /** Delivers what a person approved, which completes the run. */
  DELIVER,
  /** Turns the approved design into a project for the agent to write code in (PRD-007). */
  SCAFFOLD,
  /** Has the sandbox build and test the code the agent submitted (PRD-009). */
  BUILD
}
