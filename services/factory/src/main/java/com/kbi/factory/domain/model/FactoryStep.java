package com.kbi.factory.domain.model;

/** A step the factory itself runs, as a job, while a run is {@code FACTORY_RUNNING}. */
public enum FactoryStep {
  /** Checks what the agent submitted; a person then decides. */
  CHECK_SUBMISSION,
  /** Delivers what a person approved, which completes the run. */
  DELIVER
}
