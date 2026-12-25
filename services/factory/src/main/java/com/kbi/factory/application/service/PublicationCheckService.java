package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.CheckResult;
import com.kbi.factory.application.model.result.RemotePullRequest;
import com.kbi.factory.application.model.result.RerunOutcome;
import com.kbi.factory.application.model.result.ResultEffect;
import com.kbi.factory.application.port.in.CheckPublicationsUseCase;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.TrackingPorts;
import com.kbi.factory.application.service.ports.TrackingSettings;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunState;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Looks at the pull requests of unfinished runs and acts on what became of them (PRD-013). The Git
 * host is asked each time, so a webhook that is lost, repeated or out of order changes nothing: it
 * only makes the look happen sooner.
 */
public final class PublicationCheckService implements CheckPublicationsUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(PublicationCheckService.class);
  private static final String ACTOR = "system:orchestrator";

  private final TrackingPorts ports;
  private final TrackingSettings settings;
  private final AuditTrail audit;
  private final RunResults results;

  /** Wires the looks to their ports. */
  public PublicationCheckService(
      TrackingPorts ports, AuditPorts auditPorts, TrackingSettings settings) {
    this.ports = ports;
    this.settings = settings;
    this.audit = new AuditTrail(auditPorts);
    this.results =
        new RunResults(new RunChanges(ports.runs(), audit), ports.failures(), this.audit);
  }

  @Override
  public void checkDue() {
    Instant now = audit.now();
    for (Publication publication :
        ports.watch().due(now.minus(settings.staleAfter()), settings.batch())) {
      try {
        check(publication);
      } catch (ConcurrentRunChangeException e) {
        // The run moved while it was looked at; it stays due for the next look.
        LOG.atInfo()
            .addKeyValue("run.id", publication.runId().value())
            .setCause(e)
            .log("pull request look repeated later");
        continue;
      } catch (RuntimeException e) {
        // One repository that fails must not keep the others waiting.
        LOG.atWarn()
            .addKeyValue("run.id", publication.runId().value())
            .setCause(e)
            .log("pull request look failed");
      }
      ports.watch().looked(publication.runId(), now);
    }
  }

  private void check(Publication publication) {
    Run run = ports.runs().find(publication.projectId(), publication.runId()).orElseThrow();
    Publication.PullRequest known = Objects.requireNonNull(publication.pullRequest());
    RemotePullRequest pull =
        ports.pulls().pullRequest(publication.repository(), known.number()).orElse(null);
    if (pull == null) {
      return;
    }
    if (!pull.open()) {
      if (pull.merged()) {
        review(publication, pull.head());
      }
      results.ended(run, pull.merged(), ACTOR);
      return;
    }
    String head =
        ports.git().branchHead(publication.repository(), publication.branch()).orElse(null);
    if (head == null) {
      return;
    }
    if (!publication.wrote(head)) {
      review(publication, head);
      return;
    }
    if (publication.unreviewedCommit() != null) {
      ports.watch().unreviewed(publication.runId(), null, null);
    }
    if (run.state() == RunState.WAITING_FOR_MERGE) {
      checks(run, publication, head);
    }
  }

  /** Tells the team once about a commit that the factory did not make (FR-005). */
  private void review(Publication publication, String head) {
    if (publication.wrote(head) || head.equals(publication.unreviewedCommit())) {
      return;
    }
    comment(
        publication,
        "Commit "
            + head
            + " was added after the software factory's code was approved. It was not reviewed"
            + " there; the team needs to review it before merging.");
    ports
        .watch()
        .unreviewed(
            publication.runId(),
            head,
            audit.event(
                ACTOR,
                publication.projectId(),
                AuditAction.RUN_UNREVIEWED_COMMIT,
                "run/" + publication.runId().value(),
                audit.now()));
  }

  private void checks(Run run, Publication publication, String head) {
    List<CheckResult> failed = ports.ci().failed(publication.repository(), head);
    for (CheckResult check : failed) {
      CheckFailure failure =
          new CheckFailure(run.id(), run.projectId(), head, check.name(), check.reference(), false);
      if (results.failed(run, failure, check.url(), ACTOR) == ResultEffect.RETURNED) {
        return;
      }
    }
    rerun(run, publication, head, failed);
  }

  /** Asks once for each check that failed only once to run again (FR-004). */
  private void rerun(Run run, Publication publication, String head, List<CheckResult> failed) {
    Set<String> waiting =
        ports.failures().on(run.id(), head).stream()
            .filter(failure -> !failure.rerunAsked())
            .map(CheckFailure::check)
            .collect(Collectors.toSet());
    Map<String, Set<String>> asks =
        failed.stream()
            .filter(check -> waiting.contains(check.name()))
            .collect(
                Collectors.groupingBy(
                    CheckResult::rerunKey,
                    Collectors.mapping(CheckResult::name, Collectors.toSet())));
    asks.forEach((key, checks) -> ask(publication, head, key, checks));
  }

  private void ask(Publication publication, String head, String key, Set<String> checks) {
    RerunOutcome outcome = ports.ci().rerun(publication.repository(), key);
    if (outcome == RerunOutcome.LATER) {
      return;
    }
    if (outcome == RerunOutcome.NOT_POSSIBLE) {
      comment(
          publication,
          "The CI check "
              + String.join(", ", checks.stream().sorted().toList())
              + " failed and the software factory cannot run it again. Run it again; a second"
              + " failure sends the work back to be fixed.");
    }
    for (String check : checks) {
      ports
          .failures()
          .rerunAsked(
              publication.runId(),
              head,
              check,
              audit.event(
                  ACTOR,
                  publication.projectId(),
                  AuditAction.RUN_CHECK_RERUN_ASKED,
                  "run/" + publication.runId().value(),
                  audit.now()));
    }
  }

  private void comment(Publication publication, String text) {
    Publication.PullRequest pull = Objects.requireNonNull(publication.pullRequest());
    ports.pulls().comment(publication.repository(), pull.number(), text);
  }
}
