package com.kbi.factory.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a run's history. The number is the run's version after the change; the note is what
 * the person or agent who caused it wrote, such as a problem report.
 */
public record RunTransition(
    long number,
    RunState from,
    RunEvent event,
    RunState to,
    String actor,
    Instant occurredAt,
    @Nullable String note) {

  /** The history entry of the change from one run to the next. */
  public static RunTransition of(Run before, RunEvent event, Run after, String actor) {
    return new RunTransition(
        after.version(), before.state(), event, after.state(), actor, after.updatedAt(), null);
  }

  /** This entry with what its actor wrote. */
  public RunTransition withNote(@Nullable String written) {
    return new RunTransition(number, from, event, to, actor, occurredAt, written);
  }
}
