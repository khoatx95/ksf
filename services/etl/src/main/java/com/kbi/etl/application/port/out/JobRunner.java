package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.domain.model.JobKind;

/** Does the work of one kind of job, one step at a time. */
public interface JobRunner {

  /** The kind of job it runs. */
  JobKind kind();

  /**
   * Runs one step and returns once its output is durable. A step may be run again after a crash, so
   * running it twice must leave the same output as running it once.
   */
  StepResult run(StepContext context);
}
