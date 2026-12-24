package com.kbi.factory.domain.model;

import java.util.List;
import java.util.Optional;

/**
 * The project that a run starts from (PRD-007): the files of one starter version and of the
 * approved design. A locked entry names a file, or with a trailing slash a directory with
 * everything in it.
 */
public record Scaffold(StarterRef starter, List<ScaffoldFile> files, List<String> locked) {

  /** Keeps its own copies. */
  public Scaffold {
    files = List.copyOf(files);
    locked = List.copyOf(locked);
  }

  /** The file at the path; empty when the project has none. */
  public Optional<ScaffoldFile> file(String path) {
    return files.stream().filter(file -> file.path().equals(path)).findFirst();
  }

  /** Whether nobody but the factory may create, change or delete the path. */
  public boolean isLocked(String path) {
    return locked.stream()
        .anyMatch(entry -> entry.endsWith("/") ? path.startsWith(entry) : path.equals(entry));
  }
}
