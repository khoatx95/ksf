package com.kbi.factory.domain.model;

import java.util.List;

/** The build file of a scaffolded project, which the factory writes and the agent cannot change. */
public final class ProjectPom {

  /** Where the starter keeps the dependencies that a run asked for. */
  private static final String MARKER = "<!-- factory:libraries -->";

  private ProjectPom() {}

  /**
   * The build file with a dependency on each library, {@code group:artifact[:version]}; a library
   * without a version takes the one the parent manages (PRD-009 FR-002). The coordinates were
   * checked when they were submitted and cannot hold markup.
   */
  public static String withLibraries(String pom, List<String> libraries) {
    if (libraries.isEmpty()) {
      return pom;
    }
    if (!pom.contains(MARKER)) {
      throw new IllegalStateException("The starter's pom.xml has no place for libraries");
    }
    StringBuilder added = new StringBuilder(MARKER);
    for (String library : libraries) {
      List<String> parts = List.of(library.split(":", -1));
      // An earlier run of the product may have added it already (PRD-014).
      if (pom.contains(named(parts))) {
        continue;
      }
      added.append("\n    <dependency>\n      ").append(named(parts));
      if (parts.size() > 2) {
        added.append("\n      <version>").append(parts.get(2)).append("</version>");
      }
      added.append("\n    </dependency>");
    }
    return pom.replace(MARKER, added);
  }

  private static String named(List<String> library) {
    return "<groupId>"
        + library.get(0)
        + "</groupId>\n      <artifactId>"
        + library.get(1)
        + "</artifactId>";
  }
}
