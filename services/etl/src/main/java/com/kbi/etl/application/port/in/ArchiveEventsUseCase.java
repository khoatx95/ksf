package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Writes raw events to the lake (PRD-021 FR-001). */
public interface ArchiveEventsUseCase {

  /** The datasets whose events are kept. */
  List<DatasetName> datasets();

  /** For each partition, the offset after the last one that the lake has. */
  Map<Integer, Long> next(DatasetName dataset, String topicId, Set<Integer> partitions);

  /** Stores the messages of one topic; those that the lake has already are left out. */
  void archive(DatasetName dataset, String topicId, List<RawMessage> messages);
}
