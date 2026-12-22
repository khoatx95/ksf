package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.RunEvent;

/**
 * What a factory step decided: how the run goes on, and whether this counts as a failed attempt of
 * the step, for example because it sends the work back to the agent to be fixed.
 */
public record StepOutcome(RunEvent event, boolean failed) {

  /** The step succeeded and the run goes on with the event. */
  public static StepOutcome passed(RunEvent event) {
    return new StepOutcome(event, false);
  }

  /** The step failed because of what the agent submitted; the agent gets it back. */
  public static StepOutcome sentBack() {
    return new StepOutcome(RunEvent.NEEDS_AGENT, true);
  }
}
