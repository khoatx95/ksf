package com.kbi.etl.domain.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One execution of a job.
 *
 * @param definitionVersion the version of the job, or of its source, that the run uses
 * @param scheduledFor the time of the schedule that the run answers
 */
public record Run(
    UUID id,
    JobName job,
    int definitionVersion,
    RunTrigger trigger,
    @Nullable DateRange range,
    RunState state,
    RunProgress progress,
    @Nullable Instant scheduledFor,
    Instant createdAt,
    @Nullable Instant startedAt,
    @Nullable Instant finishedAt) {

  /** The run after the event at the time. */
  public Run on(RunEvent event, Instant at) {
    RunState next = state.on(event);
    return new Run(
        id,
        job,
        definitionVersion,
        trigger,
        range,
        next,
        event == RunEvent.RESTART ? progress.restarted() : progress,
        scheduledFor,
        createdAt,
        event == RunEvent.START && startedAt == null ? at : startedAt,
        next.isLive() ? null : at);
  }

  /** The run with other progress. */
  public Run with(RunProgress other) {
    return new Run(
        id,
        job,
        definitionVersion,
        trigger,
        range,
        state,
        other,
        scheduledFor,
        createdAt,
        startedAt,
        finishedAt);
  }

  /** Whether completing the run moves the cursor of its job (FR-006). */
  public boolean movesCursor() {
    return trigger != RunTrigger.BACKFILL;
  }
}
