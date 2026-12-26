package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.Run;
import org.jspecify.annotations.Nullable;

/**
 * What a runner gets for one step.
 *
 * @param step the number of the step, from 1
 * @param cursor where the cursor of the job stands
 */
public record StepContext(JobDefinition job, Run run, int step, @Nullable String cursor) {

  /** What the last committed step left. */
  public @Nullable String checkpoint() {
    return run.progress().checkpoint();
  }
}
