package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;

/** Reads a project the caller belongs to. */
public interface GetProjectUseCase {

  /** The project, if the caller belongs to it. */
  Project get(Caller caller, ProjectId projectId);
}
