package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/** Reads the stored versions of specs and designs. */
public interface SubmissionReader {

  /** The latest spec version of the run. */
  OptionalInt latestSpec(RunId runId);

  /** The latest design version of the run. */
  OptionalInt latestDesign(RunId runId);

  /** The design version of the project with its digest. */
  Optional<DesignRevision> findDesign(ProjectId projectId, int version);

  /** The spec of this version, as it was submitted. */
  Optional<String> findSpec(ProjectId projectId, int version);

  /** The paths of the files of a design version, in path order. */
  List<String> designFiles(ProjectId projectId, int version);

  /** One file of a design version. */
  Optional<String> findDesignFile(ProjectId projectId, int version, String path);
}
