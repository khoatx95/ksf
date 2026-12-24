package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DesignReview;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** Reads the latest design of a run for its review (PRD-006 FR-002, FR-003). */
public interface ReviewDesignUseCase {

  /** The review, for a member of the project. */
  DesignReview review(Caller caller, ProjectId projectId, RunId runId);
}
