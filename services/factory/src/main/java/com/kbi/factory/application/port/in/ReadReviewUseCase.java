package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;

/** The automated review of a run's code (PRD-010). */
public interface ReadReviewUseCase {

  /** The latest review of a run of the caller's project; empty while nothing was reviewed. */
  Optional<CodeReview> review(Caller caller, ProjectId projectId, RunId runId);
}
