package com.kbi.etl.adapter.out.job;

import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.port.out.JobRunner;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;

/** Takes the steps of a probe: each waits a little, and one can be told to fail. */
public final class ProbeRunner implements JobRunner {

  private static final int MAX_STEPS = 1000;
  private static final int MAX_WAIT_MILLIS = 600_000;

  @Override
  public JobKind kind() {
    return JobKind.PROBE;
  }

  @Override
  public StepResult run(StepContext context) {
    JobDefinition job = context.job();
    int steps = job.option("steps", 1, 1, MAX_STEPS);
    if (context.step() == job.option("failAtStep", 0, 0, MAX_STEPS)) {
      throw new StepFailedException("The probe fails at step " + context.step(), null);
    }
    pause(job.option("stepMillis", 0, 0, MAX_WAIT_MILLIS));
    return context.step() < steps
        ? StepResult.next("step-" + context.step())
        : StepResult.done(context.run().id().toString());
  }

  private static void pause(int millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new StepFailedException("The probe was interrupted", e);
    }
  }
}
