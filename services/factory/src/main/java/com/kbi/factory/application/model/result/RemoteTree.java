package com.kbi.factory.application.model.result;

import java.util.Map;

/**
 * The files of a commit on the Git host.
 *
 * @param treeId the ID of the commit's tree
 * @param files the ID of the content of each file, by its path
 */
public record RemoteTree(String treeId, Map<String, String> files) {

  /** Keeps its own copy. */
  public RemoteTree {
    files = Map.copyOf(files);
  }
}
