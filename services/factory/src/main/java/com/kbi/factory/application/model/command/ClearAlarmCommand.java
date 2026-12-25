package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** An approver's verdict that a blocking result is a false alarm. */
public record ClearAlarmCommand(ProjectId projectId, RunId runId, String alarmId, String reason) {}
