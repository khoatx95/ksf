package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of runs, newest first; {@code nextCursor} is absent on the last page. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunPageResponse(List<RunResponse> items, @Nullable String nextCursor) {

  /** Copies the items so the response cannot change. */
  public RunPageResponse {
    items = List.copyOf(items);
  }
}
