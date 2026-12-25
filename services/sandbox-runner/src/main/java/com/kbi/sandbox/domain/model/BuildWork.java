package com.kbi.sandbox.domain.model;

import java.util.List;
import java.util.UUID;

/** One build the factory asks for: the whole project and the libraries it wants. */
public record BuildWork(UUID id, List<ProjectFile> files, List<Library> libraries) {

  /** Keeps its own copies. */
  public BuildWork {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
  }
}
