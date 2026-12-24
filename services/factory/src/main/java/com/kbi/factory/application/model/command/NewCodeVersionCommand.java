package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.FileChange;
import java.util.List;

/** A code version to store, which gets its number when it is stored (PRD-008 AC-001). */
public record NewCodeVersionCommand(
    int baseVersion,
    ContentDigest treeDigest,
    List<String> libraries,
    List<String> rules,
    List<FileChange> changes) {

  /** Keeps its own copies. */
  public NewCodeVersionCommand {
    libraries = List.copyOf(libraries);
    rules = List.copyOf(rules);
    changes = List.copyOf(changes);
  }
}
