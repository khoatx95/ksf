package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.DesignSnapshot;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.domain.exception.DesignNotFoundException;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SpecOutline;
import java.util.List;

/** Loads stored designs for the review and the decision about them. */
final class DesignReviews {

  private final SubmissionReader versions;
  private final SubmissionChecker checker;

  DesignReviews(SubmissionReader versions, SubmissionChecker checker) {
    this.versions = versions;
    this.checker = checker;
  }

  /** The latest design of the run; fails when it has none. */
  DesignRevision latest(ProjectId projectId, RunId runId) {
    return versions.latestDesign(runId).stream()
        .mapToObj(version -> revision(projectId, version))
        .findFirst()
        .orElseThrow(DesignNotFoundException::new);
  }

  DesignSnapshot snapshot(ProjectId projectId, int version) {
    DesignRevision revision = revision(projectId, version);
    String spec =
        versions
            .findSpec(projectId, revision.specVersion())
            .orElseThrow(DesignNotFoundException::new);
    List<MigrationFile> migrations =
        versions.designFiles(projectId, version).stream()
            .filter(path -> path.startsWith(MigrationFile.DIRECTORY))
            .map(path ->
                new MigrationFile(
                    path.substring(MigrationFile.DIRECTORY.length()),
                    file(projectId, version, path)))
            .toList();
    String contract = file(projectId, version, DesignDocument.CONTRACT_PATH);
    return new DesignSnapshot(revision, spec, new DesignDocument(contract, migrations));
  }

  /** The questions of the spec that nobody answered. */
  List<String> unanswered(String spec) {
    SpecOutline outline = checker.checkSpec(spec).outline();
    return outline == null ? List.of() : outline.unansweredQuestions();
  }

  private DesignRevision revision(ProjectId projectId, int version) {
    return versions.findDesign(projectId, version).orElseThrow(DesignNotFoundException::new);
  }

  private String file(ProjectId projectId, int version, String path) {
    return versions
        .findDesignFile(projectId, version, path)
        .orElseThrow(DesignNotFoundException::new);
  }
}
