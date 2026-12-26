package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.ObjectNode;

/** The dead letters to replay. */
public record ReplayRequest(
    @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Letter> letters) {

  /**
   * One dead letter.
   *
   * @param event the corrected event; absent to replay the event as it was
   */
  public record Letter(@NotNull @Min(0) Long offset, @Nullable ObjectNode event) {}
}
