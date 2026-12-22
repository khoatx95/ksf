package com.kbi.factory.domain.model;

import java.time.Instant;

/** One entry of a run's history. The number is the run's version after the change. */
public record RunTransition(
    long number, RunState from, RunEvent event, RunState to, String actor, Instant occurredAt) {

  /** The history entry of the change from one run to the next. */
  public static RunTransition of(Run before, RunEvent event, Run after, String actor) {
    return new RunTransition(
        after.version(), before.state(), event, after.state(), actor, after.updatedAt());
  }
}
