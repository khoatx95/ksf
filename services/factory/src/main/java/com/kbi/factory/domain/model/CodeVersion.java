package com.kbi.factory.domain.model;

import java.util.List;

/**
 * One immutable version of a run's code (PRD-008 AC-001): the changes against the version before
 * it, kept by the store, and what they amount to.
 *
 * @param number within the project, from 1
 * @param baseVersion the version of the run it changes; 0 for the scaffolded project
 * @param treeDigest of the whole project at this version, the thing that is built and approved
 * @param libraries the libraries the project wants beyond the starter's
 * @param rules the numbered rules that the project's tests name
 */
public record CodeVersion(
    int number,
    RunId runId,
    int baseVersion,
    ContentDigest treeDigest,
    List<String> libraries,
    List<String> rules) {

  /** Keeps its own copies. */
  public CodeVersion {
    libraries = List.copyOf(libraries);
    rules = List.copyOf(rules);
  }
}
