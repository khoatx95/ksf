package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** The changes a person or agent makes to a run, each with its history entry and audit event. */
final class RunChanges {

  private final RunStore runs;
  private final AuditTrail audit;

  RunChanges(RunStore runs, AuditTrail audit) {
    this.runs = runs;
    this.audit = audit;
  }

  /** The run after the event, stored with the job the new state requires. */
  Run apply(Caller caller, Run before, RunEvent event, @Nullable FactoryStep nextStep) {
    Instant now = audit.now();
    Run after = before.on(event, now);
    AuditEvent recorded = event(caller.subject(), after, action(event), now);
    runs.apply(
        new RunChangeCommand(
            after,
            RunTransition.of(before, event, after, caller.subject()),
            recorded,
            nextStep,
            null));
    audit.published(recorded);
    return after;
  }

  AuditEvent event(String actor, Run run, AuditAction action, Instant at) {
    return audit.event(actor, run.projectId(), action, target(run), at);
  }

  static String target(Run run) {
    return "run/" + run.id().value();
  }

  private static AuditAction action(RunEvent event) {
    return switch (event) {
      case CLAIM -> AuditAction.RUN_CLAIMED;
      case SUBMIT -> AuditAction.RUN_WORK_SUBMITTED;
      case APPROVE -> AuditAction.RUN_APPROVED;
      case STOP -> AuditAction.RUN_STOPPED;
      default -> AuditAction.RUN_ADVANCED;
    };
  }
}
