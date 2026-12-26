package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.query.RowQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Reads published tables, and cannot change them (PRD-024 FR-003). */
public interface PublishedRows {

  /** Rows with the values of the columns of the dataset, in their order; null for an empty one. */
  List<List<@Nullable Object>> read(RowQuery query);

  /** When the copy of the gold table was loaded; empty when there is none. */
  Optional<Instant> loadedAt(String goldTable);
}
