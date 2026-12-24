package com.kbi.factory.domain.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What an agent wants to change in a project (PRD-008 FR-001).
 *
 * @param files the new and changed files, each with its whole content
 * @param deletions the paths of the files to remove
 * @param libraries every library the project wants beyond the starter's, as {@code group:artifact}
 *     or {@code group:artifact:version}; null to keep the ones of the base version
 */
public record CodeChange(
    List<SourceFile> files, List<String> deletions, @Nullable List<String> libraries) {

  /** Keeps its own copies. */
  public CodeChange {
    files = List.copyOf(files);
    deletions = List.copyOf(deletions);
    libraries = libraries == null ? null : List.copyOf(libraries);
  }
}
