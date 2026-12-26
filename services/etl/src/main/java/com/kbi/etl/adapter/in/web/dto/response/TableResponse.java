package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A table of the lake at its latest version. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TableResponse(
    String layer,
    String name,
    @Nullable String owner,
    @Nullable String description,
    long version,
    Instant changedAt,
    long rows,
    List<Column> columns) {

  /** A column and its type. */
  public record Column(String name, String type) {}
}
