package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ProjectFile;
import com.kbi.factory.domain.model.ProjectId;

/** Reads what a member of a project, or their agent, may read (PRD-004 FR-007). */
public interface ReadProjectFilesUseCase {

  /** The file at the path. */
  ProjectFile read(Caller caller, ProjectId projectId, String path);
}
