package com.kbi.etl.application.model.result;

import org.jspecify.annotations.Nullable;

/**
 * A step whose output is durable.
 *
 * @param checkpoint what the next step needs, also on another worker
 * @param last whether the job is done
 * @param cursor with the last step, where the cursor of the job moves to; absent when it stays
 */
public record StepResult(@Nullable String checkpoint, boolean last, @Nullable String cursor) {

  /** A step that others follow. */
  public static StepResult next(String checkpoint) {
    return new StepResult(checkpoint, false, null);
  }

  /** The last step. */
  public static StepResult done(@Nullable String cursor) {
    return new StepResult(null, true, cursor);
  }
}
