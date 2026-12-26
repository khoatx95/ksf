package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.RuleResult;
import java.util.List;

/** Remembers how each dataset did by its rules when it was checked last. */
public interface QualityStore {

  /** Stores the results in place of earlier ones of the same rules. */
  void record(List<RuleResult> results);

  /** All results, by dataset and rule. */
  List<RuleResult> list();
}
