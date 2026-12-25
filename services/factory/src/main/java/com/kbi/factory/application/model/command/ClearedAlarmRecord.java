package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import org.jspecify.annotations.Nullable;

/**
 * A cleared alarm to store.
 *
 * @param run as it was when the alarm was looked at
 * @param earlier how many alarms of the run were cleared then
 * @param change of the run when nothing holds the code back any more
 */
public record ClearedAlarmRecord(
    ProjectId projectId,
    Run run,
    ClearedAlarm alarm,
    int earlier,
    AuditEvent event,
    @Nullable RunChangeCommand change) {}
