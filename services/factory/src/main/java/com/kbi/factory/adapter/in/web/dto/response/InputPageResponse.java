package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of input versions; {@code nextCursor} is absent on the last page. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record InputPageResponse(List<InputVersionResponse> items, @Nullable String nextCursor) {

  /** Copies the items so the response cannot change. */
  public InputPageResponse {
    items = List.copyOf(items);
  }
}
