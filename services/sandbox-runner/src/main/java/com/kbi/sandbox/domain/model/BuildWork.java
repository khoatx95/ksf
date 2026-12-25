package com.kbi.sandbox.domain.model;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One build the factory asks for: the whole project and the libraries it wants, and whether the
 * code is to be reviewed once it builds.
 */
public record BuildWork(
    UUID id, List<ProjectFile> files, List<Library> libraries, @Nullable ReviewOrder review) {

  /** Keeps its own copies. */
  public BuildWork {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
  }
}
