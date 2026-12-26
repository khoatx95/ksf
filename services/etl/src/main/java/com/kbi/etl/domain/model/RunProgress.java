package com.kbi.etl.domain.model;

import org.jspecify.annotations.Nullable;

/**
 * How far a run got.
 *
 * @param committedSteps the steps whose output is kept; the next one is this plus one
 * @param checkpoint what the last committed step left for the next one
 * @param attempts the failed attempts of the step under way
 * @param failure why the last attempt failed
 */
public record RunProgress(
    int committedSteps, @Nullable String checkpoint, int attempts, @Nullable String failure) {

  public static final RunProgress NONE = new RunProgress(0, null, 0, null);

  /** The progress after another step was committed. */
  public RunProgress committed(@Nullable String next) {
    return new RunProgress(committedSteps + 1, next, 0, null);
  }

  /** The progress after an attempt of the next step failed. */
  public RunProgress failed(String reason) {
    return new RunProgress(committedSteps, checkpoint, attempts + 1, reason);
  }

  /** The progress of a run that a person starts again: the same steps, new attempts. */
  public RunProgress restarted() {
    return new RunProgress(committedSteps, checkpoint, 0, null);
  }
}
