package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.ExtractionCursor;
import java.util.List;

/**
 * How far a run of the extractor got; its checkpoint.
 *
 * @param from the cursor that the run began with
 * @param schemaVersion the schema that the run checks its records against
 */
public record ExtractionProgress(
    ExtractionCursor from, int schemaVersion, List<PartitionProgress> partitions) {

  /** Copies the partitions. */
  public ExtractionProgress {
    partitions = List.copyOf(partitions);
  }
}
