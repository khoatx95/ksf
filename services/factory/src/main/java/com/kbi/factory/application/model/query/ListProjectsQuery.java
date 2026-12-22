package com.kbi.factory.application.model.query;

import org.jspecify.annotations.Nullable;

/** One page of the caller's projects in name order, after the given name. */
public record ListProjectsQuery(int limit, @Nullable String afterName) {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;

  /** Refuses a page size outside the limits. */
  public ListProjectsQuery {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be 1 to " + MAX_LIMIT);
    }
  }
}
