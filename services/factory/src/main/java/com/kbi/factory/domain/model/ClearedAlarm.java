package com.kbi.factory.domain.model;

import java.time.Instant;

/**
 * A blocking result that an approver called a false alarm (PRD-011 FR-005).
 *
 * @param alarmId of a finding, or of a weakly tested rule
 * @param codeVersion the version the person looked at; a cleared rule counts for this one only
 * @param summary what was cleared, as the person saw it
 */
public record ClearedAlarm(
    String alarmId, int codeVersion, String summary, String reason, String clearedBy, Instant at) {}
