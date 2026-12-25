package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import java.util.UUID;

/** A build for the runner: the whole project and the libraries it wants. */
public record BuildAssignment(UUID buildId, List<SourceFile> files, List<String> libraries) {

  /** Keeps its own copies. */
  public BuildAssignment {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
  }
}
