package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ClearAlarmCommand;
import com.kbi.factory.application.model.command.ClearedAlarmRecord;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.ClearAlarmUseCase;
import com.kbi.factory.application.port.out.AlarmStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.AlarmNotFoundException;
import com.kbi.factory.domain.exception.InvalidDecisionException;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.ReviewNotFoundException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Clears false alarms (PRD-011 FR-005). An approver says why a blocking result is none; when
 * nothing else holds the latest code back, the run waits for approval.
 */
public final class ClearAlarmService implements ClearAlarmUseCase {

  private static final int MAX_REASON = 4000;

  private final RunPorts runs;
  private final BuildPorts builds;
  private final AlarmStore alarms;
  private final DecisionPorts decisions;
  private final ProjectAccess access;
  private final AuditTrail audit;

  /** Wires the use case to its ports. */
  public ClearAlarmService(
      RunPorts runs,
      BuildPorts builds,
      AlarmStore alarms,
      DecisionPorts decisions,
      AccessPorts accessPorts,
      AuditPorts auditPorts) {
    this.runs = runs;
    this.builds = builds;
    this.alarms = alarms;
    this.decisions = decisions;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
  }

  @Override
  public Run clear(Caller caller, ClearAlarmCommand command) {
    access.requireApprover(caller, command.projectId());
    String reason = command.reason().strip();
    if (reason.isEmpty() || reason.length() > MAX_REASON) {
      throw new InvalidDecisionException(
          "Clearing an alarm needs a reason of 1 to 4000 characters");
    }
    Run run =
        runs.runs()
            .find(command.projectId(), command.runId())
            .orElseThrow(RunNotFoundException::new);
    if (run.state() != RunState.PAUSED && run.state() != RunState.WAITING_FOR_AGENT) {
      throw new InvalidRunTransitionException();
    }
    CodeReview review = latestReview(run);
    List<ClearedAlarm> earlier = builds.builds().clearedAlarms(run.id());
    String summary =
        review.openAlarm(command.alarmId(), earlier).orElseThrow(AlarmNotFoundException::new);
    Instant now = audit.now();
    ClearedAlarm alarm =
        new ClearedAlarm(
            command.alarmId(), review.codeVersion(), summary, reason, caller.subject(), now);
    List<ClearedAlarm> all = new ArrayList<>(earlier);
    all.add(alarm);
    Run after = review.blocks(all) ? run : run.on(RunEvent.ALARMS_CLEARED, now);
    AuditEvent event =
        audit.event(
            caller.subject(),
            run.projectId(),
            AuditAction.RUN_ALARM_CLEARED,
            RunChanges.target(run),
            now);
    alarms.clear(
        new ClearedAlarmRecord(
            run.projectId(), run, alarm, earlier.size(), event, moved(run, after, event)));
    audit.published(event);
    decisions.metrics().alarmCleared();
    return after;
  }

  /** The review of the code that is the run's now. */
  private CodeReview latestReview(Run run) {
    int version = builds.code().currentVersion(run.id());
    return builds
        .builds()
        .latest(run.id())
        .filter(build -> build.codeVersion() == version)
        .flatMap(build -> builds.builds().review(build.id()))
        .orElseThrow(ReviewNotFoundException::new);
  }

  private static @Nullable RunChangeCommand moved(Run before, Run after, AuditEvent event) {
    if (after.equals(before)) {
      return null;
    }
    return new RunChangeCommand(
        after,
        RunTransition.of(before, RunEvent.ALARMS_CLEARED, after, event.actor()),
        event,
        null,
        null,
        null,
        false);
  }
}
