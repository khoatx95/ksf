package com.kbi.factory.application.model.query;

import com.kbi.factory.domain.model.ProjectId;

/** One page of a project's input versions in number order, after the given number. */
public record ListInputsQuery(ProjectId projectId, int limit, int afterNumber) {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;

  /** Refuses a page size outside the limits. */
  public ListInputsQuery {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be 1 to " + MAX_LIMIT);
    }
  }
}
