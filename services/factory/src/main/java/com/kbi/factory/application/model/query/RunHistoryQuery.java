package com.kbi.factory.application.model.query;

import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** One page of a run's history, oldest first, after the given entry number. */
public record RunHistoryQuery(ProjectId projectId, RunId runId, int limit, long afterNumber) {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;

  /** Refuses a page size outside the limits. */
  public RunHistoryQuery {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be 1 to " + MAX_LIMIT);
    }
  }
}
