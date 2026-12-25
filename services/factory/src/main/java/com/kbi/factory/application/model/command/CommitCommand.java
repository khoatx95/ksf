package com.kbi.factory.application.model.command;

import java.util.List;

/**
 * A commit to make.
 *
 * @param treeId the tree it holds
 * @param parents the commits it follows
 * @param message its message
 */
public record CommitCommand(String treeId, List<String> parents, String message) {

  /** Keeps its own copy. */
  public CommitCommand {
    parents = List.copyOf(parents);
  }
}
