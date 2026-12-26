package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.result.CleanResult;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

/** Turns raw events into clean ones (PRD-019 FR-001 to FR-004). */
public interface CleanEventUseCase {

  /**
   * Decides what becomes of one event. It never throws, because an event that stops the processor
   * stops all events behind it.
   *
   * @param remember remembers the ID of a source for 24 hours; false when it was there. Kept by
   *     whoever delivers the events, so that both change together
   * @param references finds the latest clean event with a key in a reference dataset
   */
  CleanResult clean(
      ReceivedEvent event,
      BiPredicate<String, String> remember,
      BiFunction<DatasetName, String, Optional<String>> references);

  /** The datasets whose events are cleaned. */
  List<EventDataset> datasets();
}
