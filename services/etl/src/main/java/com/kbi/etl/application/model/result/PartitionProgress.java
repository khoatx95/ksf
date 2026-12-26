package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.ExtractionCursor;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * How far one partition of an extraction got.
 *
 * @param position where the next chunk begins; absent before the first page and after the last
 * @param high the latest change among its records
 */
public record PartitionProgress(
    @Nullable String partition,
    boolean done,
    @Nullable String position,
    ExtractionCursor high,
    List<LakePart> parts,
    List<LakePart> rejected) {

  /** Copies the parts. */
  public PartitionProgress {
    parts = List.copyOf(parts);
    rejected = List.copyOf(rejected);
  }
}
