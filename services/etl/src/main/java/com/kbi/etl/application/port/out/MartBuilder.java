package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.MartResult;
import java.util.List;

/** Builds the marts and publishes those whose tests pass (PRD-022 FR-004). */
public interface MartBuilder {

  /**
   * Builds all marts.
   *
   * @throws com.kbi.etl.domain.exception.StepFailedException when no mart could be judged
   */
  List<MartResult> build();
}
