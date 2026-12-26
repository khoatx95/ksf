package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A request to erase a person; it never tells whom. */
public record ErasureResponse(
    UUID id,
    String personKind,
    String requestedBy,
    Instant requestedAt,
    Instant dueAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant completedAt,
    List<Store> stores) {

  /** What was done in one store. */
  public record Store(String name, long erasedRecords, boolean isClean, Instant checkedAt) {}
}
