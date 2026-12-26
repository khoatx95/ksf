package com.kbi.etl.application.service.quality;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.port.in.ReadQualityUseCase;
import com.kbi.etl.application.port.out.QualityStore;
import com.kbi.etl.domain.model.Role;
import java.time.Clock;
import java.util.Comparator;

/** Shows the last results of the quality rules. */
public final class QualityService implements ReadQualityUseCase {

  private final QualityStore results;
  private final Clock clock;

  /** Reads the results. */
  public QualityService(QualityStore results, Clock clock) {
    this.results = results;
    this.clock = clock;
  }

  @Override
  public Page<RuleResult> list(Caller caller, PageQuery page) {
    caller.require(Role.READER);
    return Page.of(
        results.list().stream()
            .sorted(Comparator.comparing(QualityService::position))
            .filter(result -> page.after() == null || position(result).compareTo(page.after()) > 0)
            .limit(page.limit() + 1L)
            .toList(),
        page.limit(),
        QualityService::position);
  }

  private static String position(RuleResult result) {
    return result.dataset().value() + "/" + result.rule();
  }

  @Override
  public boolean isMet(RuleResult result) {
    return result.isMetAt(clock.instant());
  }
}
