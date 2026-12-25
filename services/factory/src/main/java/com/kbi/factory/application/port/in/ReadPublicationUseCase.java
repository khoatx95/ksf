package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RunId;

/** Reads what was published for a run (PRD-012). */
public interface ReadPublicationUseCase {

  /** The publication of the run, for a member of its project. */
  Publication read(Caller caller, ProjectId projectId, RunId runId);
}
