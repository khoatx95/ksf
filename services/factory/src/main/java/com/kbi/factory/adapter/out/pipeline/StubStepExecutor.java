package com.kbi.factory.adapter.out.pipeline;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;

/**
 * The stub steps of PRD-003: they do no work and always succeed, so the orchestration can run
 * before the real steps of later milestones exist.
 */
public final class StubStepExecutor implements StepExecutor {

  @Override
  public StepOutcome execute(Run run, FactoryStep step) {
    return StepOutcome.passed(
        switch (step) {
          case CHECK_SUBMISSION -> RunEvent.NEEDS_APPROVAL;
          case DELIVER -> RunEvent.COMPLETE;
          case SCAFFOLD -> throw new IllegalStateException("The scaffold step is not a stub");
        });
  }
}
