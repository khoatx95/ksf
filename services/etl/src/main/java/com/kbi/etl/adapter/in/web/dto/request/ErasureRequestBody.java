package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Whom to erase. */
public record ErasureRequestBody(
    @NotNull @Size(max = 63) String personKind, @NotNull @Size(max = 200) String identifier) {

  /** Leaves the identifier out, so that no log has it. */
  @Override
  public String toString() {
    return "ErasureRequestBody[personKind=" + personKind + "]";
  }
}
