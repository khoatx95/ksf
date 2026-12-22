package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;

/** A project as a list shows it. */
public record ProjectSummary(ProjectId id, ProjectName name, boolean requiresSecondApprover) {}
