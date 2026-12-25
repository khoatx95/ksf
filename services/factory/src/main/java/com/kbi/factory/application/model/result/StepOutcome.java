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
 * @param note why the run goes on like this, for people and the agent; null when that says itself
 */
public record StepOutcome(
    @Nullable RunEvent event, boolean failed, @Nullable Duration again, @Nullable String note) {

  /** What the history of a run keeps of a note. */
  private static final int NOTE_LENGTH = 4000;

  /** The step succeeded and the run goes on with the event. */
  public static StepOutcome passed(RunEvent event) {
    return new StepOutcome(event, false, null, null);
  }

  /** The step failed because of what the agent submitted; the agent gets it back. */
  public static StepOutcome sentBack() {
    return new StepOutcome(RunEvent.NEEDS_AGENT, true, null, null);
  }

  /** The step cannot go on without a person, through no fault of the agent. */
  public static StepOutcome needsPerson() {
    return new StepOutcome(RunEvent.LIMIT_REACHED, false, null, null);
  }

  /** The step waits for something outside the factory; nothing is counted. */
  public static StepOutcome waiting(Duration again) {
    return new StepOutcome(null, false, again, null);
  }

  /** What was approved does not fit {@code main}; the agent gets it back (PRD-012 FR-002). */
  public static StepOutcome conflicted(String note) {
    return new StepOutcome(RunEvent.PUBLISH_CONFLICT, true, null, shortened(note));
  }

  /** Publishing needs something that only a person can do. */
  public static StepOutcome blocked(String note) {
    return new StepOutcome(RunEvent.PUBLISH_BLOCKED, false, null, shortened(note));
  }

  /** The contract or the migrations on {@code main} changed under the run (PRD-014 FR-003). */
  public static StepOutcome mainChanged(String note) {
    return new StepOutcome(RunEvent.MAIN_CHANGED, false, null, shortened(note));
  }

  private static String shortened(String note) {
    return note.substring(0, Math.min(note.length(), NOTE_LENGTH));
  }
}
