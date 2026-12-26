package com.kbi.etl.application.model.result;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of a source and the position of the next; absent after the last. */
public record SourcePage(List<SourceRecord> records, @Nullable String next) {

  /** Copies the records. */
  public SourcePage {
    records = List.copyOf(records);
  }
}
