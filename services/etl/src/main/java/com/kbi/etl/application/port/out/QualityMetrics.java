package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.QualityCondition;
import com.kbi.etl.application.model.result.QualityFinding;
import java.util.List;

/** Shows what is wrong with data at the moment (PRD-023 FR-003). */
public interface QualityMetrics {

  /** Shows the findings in place of the earlier ones about the condition. */
  void show(QualityCondition condition, List<QualityFinding> findings);
}
