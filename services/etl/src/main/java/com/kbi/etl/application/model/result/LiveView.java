package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * How many clean events of a dataset arrived in the last minutes.
 *
 * @param latestEventAt when the newest event was received; null when none came
 * @param minutes the oldest first, up to the one that is not over yet
 */
public record LiveView(
    DatasetName dataset, Instant measuredAt, @Nullable Instant latestEventAt, List<Count> minutes) {

  /** The events of one minute. */
  public record Count(Instant start, long events) {}

  /** Copies the minutes. */
  public LiveView {
    minutes = List.copyOf(minutes);
  }
}
