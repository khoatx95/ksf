package com.kbi.sandbox.domain.model;

import java.util.List;

/**
 * One file of the project to build. Its path stays below the project: it becomes an entry of the
 * archive that is unpacked in the container.
 */
public record ProjectFile(String path, String text) {

  /** Refuses a path that could leave the project. */
  public ProjectFile {
    List<String> segments = List.of(path.split("/", -1));
    if (segments.stream()
        .anyMatch(part -> part.isEmpty() || ".".equals(part) || "..".equals(part))) {
      throw new IllegalArgumentException("Not a path below the project: " + path);
    }
  }
}
