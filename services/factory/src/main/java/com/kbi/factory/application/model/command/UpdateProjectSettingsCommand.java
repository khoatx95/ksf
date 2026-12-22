package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ProjectId;

/** {@code expectedVersion} is the version the caller read; an older one is refused. */
public record UpdateProjectSettingsCommand(
    ProjectId projectId, long expectedVersion, boolean requiresSecondApprover) {}
