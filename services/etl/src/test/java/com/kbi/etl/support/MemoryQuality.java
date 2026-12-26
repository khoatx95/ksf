package com.kbi.etl.support;

import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.port.out.QualityStore;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;

/** Remembers the results of the rules in memory. */
public final class MemoryQuality implements QualityStore {

  private final Map<String, RuleResult> results = new ConcurrentSkipListMap<>();

  @Override
  public void record(List<RuleResult> checked) {
    checked.forEach(result -> results.put(result.dataset().value() + "/" + result.rule(), result));
  }

  @Override
  public List<RuleResult> list() {
    return List.copyOf(results.values());
  }

  /** The last result of a rule. */
  public RuleResult of(String dataset, String rule) {
    return Objects.requireNonNull(results.get(dataset + "/" + rule));
  }
}
