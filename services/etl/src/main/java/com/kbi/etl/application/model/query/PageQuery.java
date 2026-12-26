package com.kbi.etl.application.model.query;

import org.jspecify.annotations.Nullable;

/** One page of a list: at most {@code limit} entries after the key {@code after}. */
public record PageQuery(int limit, @Nullable String after) {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;
}
