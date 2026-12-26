package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.RuleResult;

/** Shows how the datasets did by their rules. */
public interface ReadQualityUseCase {

  /** The last result of each rule, by dataset and rule. */
  Page<RuleResult> list(Caller caller, PageQuery page);

  /** Whether the rule is met at the moment. */
  boolean isMet(RuleResult result);
}
