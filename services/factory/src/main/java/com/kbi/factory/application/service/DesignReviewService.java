package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DesignComparison;
import com.kbi.factory.application.model.result.DesignReview;
import com.kbi.factory.application.model.result.DesignSnapshot;
import com.kbi.factory.application.port.in.ReviewDesignUseCase;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.BreakingChange;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Puts together what a person looks at before deciding on a design (PRD-006 FR-002, FR-003). */
public final class DesignReviewService implements ReviewDesignUseCase {

  private final RunPorts runs;
  private final DecisionPorts ports;
  private final ProjectAccess access;
  private final DesignReviews designs;

  private final ScaffoldStore scaffolds;
  private final MainStore main;

  /** Wires the use case to its ports. */
  public DesignReviewService(
      RunPorts runs,
      DecisionPorts ports,
      AccessPorts accessPorts,
      ScaffoldStore scaffolds,
      MainStore main) {
    this.main = main;
    this.scaffolds = scaffolds;
    this.runs = runs;
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.designs = new DesignReviews(ports.versions(), ports.checker());
  }

  @Override
  public DesignReview review(Caller caller, ProjectId projectId, RunId runId) {
    Project project = access.requireMember(caller, projectId);
    Run run = runs.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
    DesignRevision latest = designs.latest(projectId, runId);
    DesignSnapshot current = designs.snapshot(projectId, latest.version());
    return new DesignReview(
        run,
        current,
        designs.unanswered(current.spec()),
        ports.store().approvals(latest),
        project.requiredApprovals(),
        compared(current, ports.store().lastApprovedDesign(projectId, latest.version()), projectId),
        compared(
            current,
            ports.store().lastDecidedDesign(projectId, caller.subject(), latest.version()),
            projectId),
        // Once the run has its project, what waits for a decision is code (PRD-011).
        run.state() == RunState.WAITING_FOR_APPROVAL && !scaffolds.exists(run.id()),
        againstMain(current, projectId, runId));
  }

  private @Nullable List<BreakingChange> againstMain(
      DesignSnapshot current, ProjectId projectId, RunId runId) {
    Optional<MainSnapshot> product = main.latest(projectId, runId).filter(MainSnapshot::isProduct);
    if (product.isEmpty()) {
      return null;
    }
    List<BreakingChange> breaking = new ArrayList<>();
    String contract = product.get().contract().orElse(null);
    if (contract != null) {
      breaking.addAll(ports.comparer().breakingChanges(contract, current.design().openApi()));
      breaking.addAll(
          current
              .design()
              .changedMigrations(new DesignDocument(contract, product.get().migrations())));
    }
    return breaking;
  }

  private @Nullable DesignComparison compared(
      DesignSnapshot current, Optional<Integer> version, ProjectId projectId) {
    if (version.isEmpty()) {
      return null;
    }
    DesignSnapshot earlier = designs.snapshot(projectId, version.get());
    List<BreakingChange> breaking =
        new ArrayList<>(
            ports
                .comparer()
                .breakingChanges(earlier.design().openApi(), current.design().openApi()));
    breaking.addAll(current.design().changedMigrations(earlier.design()));
    return new DesignComparison(earlier, breaking);
  }
}
