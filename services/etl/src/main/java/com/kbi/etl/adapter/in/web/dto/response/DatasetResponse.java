package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A dataset that the client may read, with the fields that it may see. */
public record DatasetResponse(
    String name,
    String description,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant refreshedAt,
    List<Field> fields) {

  /** A field of its records. */
  public record Field(String name, String type, String description, boolean isFilter) {}
}
