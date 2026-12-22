package com.kbi.factory.application.model.query;

import com.kbi.factory.domain.model.ProjectId;

/** One page of a project's runs, newest first, with a number lower than the given one. */
public record ListRunsQuery(ProjectId projectId, int limit, int beforeNumber) {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;

  /** Refuses a page size outside the limits. */
  public ListRunsQuery {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be 1 to " + MAX_LIMIT);
    }
  }
}
