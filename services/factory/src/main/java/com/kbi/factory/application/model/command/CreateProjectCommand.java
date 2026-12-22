package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ProjectName;

/** The wish to create a project. */
public record CreateProjectCommand(ProjectName name, boolean requiresSecondApprover) {}
