package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of a run's history, oldest first; {@code nextCursor} is absent on the last page. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunHistoryResponse(List<RunTransitionResponse> items, @Nullable String nextCursor) {

  /** Copies the items so the response cannot change. */
  public RunHistoryResponse {
    items = List.copyOf(items);
  }
}
