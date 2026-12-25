package com.kbi.factory.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * One reminder about a run that waits for a person (PRD-011 FR-006).
 *
 * @param runVersion of the run when it was sent; a run that moved on is not waiting any more
 * @param number of the reminder for this wait, from 1
 */
public record Reminder(
    UUID id,
    ProjectId projectId,
    RunId runId,
    int runNumber,
    long runVersion,
    RunState state,
    int number,
    Instant waitingSince,
    Instant at) {}
