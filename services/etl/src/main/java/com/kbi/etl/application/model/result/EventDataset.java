package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Enrichment;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A dataset of events as the contract describes it.
 *
 * @param schema the JSON Schema of its raw events
 * @param timeFields where an event holds times, as JSON pointers
 * @param enrichment what its clean events get from another dataset
 * @param isReference whether other datasets are enriched from it, so that its latest event for each
 *     key is kept
 */
public record EventDataset(
    DatasetName name,
    String schema,
    List<String> timeFields,
    @Nullable Enrichment enrichment,
    boolean isReference) {

  /** Copies the places. */
  public EventDataset {
    timeFields = List.copyOf(timeFields);
  }
}
