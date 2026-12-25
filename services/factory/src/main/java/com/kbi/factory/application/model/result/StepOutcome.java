package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.RunEvent;
import java.time.Duration;
import org.jspecify.annotations.Nullable;

/**
 * What a factory step decided: how the run goes on, or that the step has to look again later, and
 * whether this counts as a failed attempt of the step, for example because it sends the work back
 * to the agent to be fixed.
 *
 * @param event how the run goes on; null while the step waits
 * @param again how long the step waits before it looks again
 */
public record StepOutcome(@Nullable RunEvent event, boolean failed, @Nullable Duration again) {

  /** The step succeeded and the run goes on with the event. */
  public static StepOutcome passed(RunEvent event) {
    return new StepOutcome(event, false, null);
  }

  /** The step failed because of what the agent submitted; the agent gets it back. */
  public static StepOutcome sentBack() {
    return new StepOutcome(RunEvent.NEEDS_AGENT, true, null);
  }

  /** The step cannot go on without a person, through no fault of the agent. */
  public static StepOutcome needsPerson() {
    return new StepOutcome(RunEvent.LIMIT_REACHED, false, null);
  }

  /** The step waits for something outside the factory; nothing is counted. */
  public static StepOutcome waiting(Duration again) {
    return new StepOutcome(null, false, again);
  }
}
