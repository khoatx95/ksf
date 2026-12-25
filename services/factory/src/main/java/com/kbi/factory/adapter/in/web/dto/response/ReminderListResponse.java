package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The runs that wait for the caller, as they were reminded of them. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReminderListResponse(List<Item> items, @Nullable String nextCursor) {

  /** Keeps its own copy. */
  public ReminderListResponse {
    items = List.copyOf(items);
  }

  /** One waiting run. */
  public record Item(
      UUID projectId,
      UUID runId,
      int runNumber,
      String state,
      int reminderNumber,
      Instant waitingSince,
      Instant remindedAt) {}
}
