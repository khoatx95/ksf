package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/** The changes people and agents make to a run, each with its history entry and audit event. */
final class RunChanges {

  private final RunStore runs;
  private final AuditTrail audit;

  RunChanges(RunStore runs, AuditTrail audit) {
    this.runs = runs;
    this.audit = audit;
  }

  /** The run after the change, stored with everything the change brings. */
  Run apply(Change change) {
    return apply(change, runs::apply);
  }

  /** The run after the change, which {@code store} writes with what else it does. */
  Run apply(Change change, Consumer<RunChangeCommand> store) {
    Instant now = audit.now();
    Run before = change.before();
    Run after = before.on(change.event(), now);
    AuditEvent recorded = event(change.actor(), after, change.action(), now);
    store.accept(
        new RunChangeCommand(
            after,
            RunTransition.of(before, change.event(), after, change.actor()).withNote(change.note()),
            recorded,
            change.nextStep(),
            null,
            change.grant(),
            change.action() == AuditAction.RUN_CLAIM_EXPIRED));
    audit.published(recorded);
    return after;
  }

  AuditEvent event(String actor, Run run, AuditAction action, Instant at) {
    return audit.event(actor, run.projectId(), action, target(run), at);
  }

  static String target(Run run) {
    return "run/" + run.id().value();
  }

  /** What happens to a run, who did it, and what comes with it. */
  record Change(
      Run before,
      RunEvent event,
      String actor,
      AuditAction action,
      @Nullable FactoryStep nextStep,
      @Nullable RunClaim grant,
      @Nullable String note) {

    static Change of(Run before, RunEvent event, String actor, AuditAction action) {
      return new Change(before, event, actor, action, null, null, null);
    }

    Change queueing(FactoryStep step) {
      return new Change(before, event, actor, action, step, grant, note);
    }

    Change granting(RunClaim claim) {
      return new Change(before, event, actor, action, nextStep, claim, note);
    }

    Change noting(String written) {
      return new Change(before, event, actor, action, nextStep, grant, written);
    }
  }
}
