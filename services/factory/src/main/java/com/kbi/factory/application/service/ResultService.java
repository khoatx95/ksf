package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ResultCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ResultEffect;
import com.kbi.factory.application.port.in.RecordResultUseCase;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.TrackingPorts;
import com.kbi.factory.domain.exception.PublicationNotFoundException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.util.Objects;

/**
 * Records a merge or CI result that a developer or administrator of the project reports, for the
 * results the factory cannot read itself (PRD-013 FR-007).
 */
public final class ResultService implements RecordResultUseCase {

  private final TrackingPorts ports;
  private final PublicationStore publications;
  private final ProjectAccess access;
  private final RunResults results;

  /** Wires the use case to its ports. */
  public ResultService(
      TrackingPorts ports,
      PublicationStore publications,
      AccessPorts accessPorts,
      AuditPorts auditPorts) {
    this.ports = ports;
    this.publications = publications;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    AuditTrail audit = new AuditTrail(auditPorts);
    this.results = new RunResults(new RunChanges(ports.runs(), audit), ports.failures(), audit);
  }

  @Override
  public ResultEffect record(
      Caller caller, ProjectId projectId, RunId runId, ResultCommand command) {
    access.requireDeveloperOrAdministrator(caller, projectId);
    Run run = ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
    Publication publication =
        publications
            .find(projectId, runId)
            .filter(found -> found.pullRequest() != null)
            .orElseThrow(PublicationNotFoundException::new);
    return switch (command.result()) {
      case MERGED -> results.ended(run, true, caller.subject());
      case CLOSED -> results.ended(run, false, caller.subject());
      case CHECK_FAILED ->
          results.failed(run, failure(run, publication, command), null, caller.subject());
    };
  }

  /**
   * The factory asks for no rerun of a failure that a person reports: it may not know the check.
   */
  private static CheckFailure failure(Run run, Publication publication, ResultCommand command) {
    return new CheckFailure(
        run.id(),
        run.projectId(),
        Objects.requireNonNull(publication.commits().confirmed()),
        Objects.requireNonNull(command.check()),
        Objects.requireNonNull(command.attempt()),
        true);
  }
}
