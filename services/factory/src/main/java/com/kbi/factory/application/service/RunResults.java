package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.ResultEffect;
import com.kbi.factory.application.port.out.CheckFailureStore;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunState;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a merge or CI result does to its run (PRD-013), whether the factory found it or a person
 * recorded it. A result heard of twice changes nothing the second time.
 */
final class RunResults {

  private final RunChanges changes;
  private final CheckFailureStore failures;
  private final AuditTrail audit;

  RunResults(RunChanges changes, CheckFailureStore failures, AuditTrail audit) {
    this.changes = changes;
    this.failures = failures;
    this.audit = audit;
  }

  /** The pull request ended: a merge completes the run, a close without one stops it. */
  ResultEffect ended(Run run, boolean merged, String actor) {
    if (run.state().isTerminal()) {
      return ResultEffect.NONE;
    }
    changes.apply(
        RunChanges.Change.of(
            run,
            merged ? RunEvent.MERGED : RunEvent.CLOSED,
            actor,
            merged ? AuditAction.RUN_MERGED : AuditAction.RUN_PULL_REQUEST_CLOSED));
    return merged ? ResultEffect.COMPLETED : ResultEffect.STOPPED;
  }

  /**
   * A check of the published commit failed. Its first failure waits for a rerun; a second one sends
   * the run back to the agent (FR-004).
   */
  ResultEffect failed(Run run, CheckFailure failure, @Nullable String url, String actor) {
    if (run.state() != RunState.WAITING_FOR_MERGE) {
      return ResultEffect.NONE;
    }
    List<CheckFailure> known =
        failures.on(run.id(), failure.commit()).stream()
            .filter(one -> one.check().equals(failure.check()))
            .toList();
    boolean heard = known.stream().anyMatch(one -> one.reference().equals(failure.reference()));
    if (!heard) {
      failures.add(failure, audit.now());
    }
    if (known.size() + (heard ? 0 : 1) < 2) {
      return heard ? ResultEffect.NONE : ResultEffect.RERUN_WANTED;
    }
    String note =
        "The CI check \""
            + failure.check()
            + "\" failed twice on commit "
            + failure.commit()
            + "; fix the cause."
            + (url == null ? "" : " " + url);
    changes.apply(
        RunChanges.Change.of(run, RunEvent.CHECKS_FAILED, actor, AuditAction.RUN_CHECKS_FAILED)
            .noting(note));
    return ResultEffect.RETURNED;
  }
}
