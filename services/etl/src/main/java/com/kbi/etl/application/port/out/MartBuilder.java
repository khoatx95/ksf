package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;
import java.util.Set;

/** Builds the marts and publishes those whose tests pass (PRD-022 FR-004). */
public interface MartBuilder {

  /**
   * Builds all marts.
   *
   * @param held datasets whose data must not reach readers; the marts that read them stay as they
   *     are (PRD-023 FR-002)
   * @throws com.kbi.etl.domain.exception.StepFailedException when no mart could be judged
   */
  List<MartResult> build(Set<DatasetName> held);
}
