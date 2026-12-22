package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ProjectId;

/** Starts a run from a stored input version. */
public record StartRunCommand(ProjectId projectId, int inputVersion) {}
