package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ReviewView;
import com.kbi.factory.application.port.in.ReadBuildUseCase;
import com.kbi.factory.application.port.in.ReadReviewUseCase;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Shows members the build and the review of a run of their project. */
public final class BuildReportService implements ReadBuildUseCase, ReadReviewUseCase {

  private final ProjectAccess access;
  private final BuildStore builds;
  private final CodeStore code;
  private final @Nullable CodeDecisionStore decisions;

  /**
   * Reads builds and reviews, after checking the membership; without {@code decisions} no code is
   * approved.
   */
  public BuildReportService(
      AccessPorts access,
      BuildStore builds,
      CodeStore code,
      @Nullable CodeDecisionStore decisions) {
    this.access = new ProjectAccess(access.projects(), access.metrics());
    this.builds = builds;
    this.code = code;
    this.decisions = decisions;
  }

  @Override
  public Optional<CodeBuild> latest(Caller caller, ProjectId projectId, RunId runId) {
    access.requireMember(caller, projectId);
    // A run of another project has no build here.
    return builds.latest(runId).filter(build -> build.projectId().equals(projectId));
  }

  @Override
  public Optional<ReviewView> review(Caller caller, ProjectId projectId, RunId runId) {
    Project project = access.requireMember(caller, projectId);
    return builds
        .latestReview(runId)
        .filter(review -> review.projectId().equals(projectId))
        .map(review -> view(project, review));
  }

  private ReviewView view(Project project, CodeReview review) {
    List<String> libraries =
        code.find(review.projectId(), review.codeVersion())
            .map(CodeVersion::libraries)
            .orElse(List.of());
    return new ReviewView(
        review,
        builds.clearedAlarms(review.runId()),
        libraries,
        decisions == null ? List.of() : decisions.approvals(review.runId(), review.codeVersion()),
        project.requiredApprovals());
  }
}
