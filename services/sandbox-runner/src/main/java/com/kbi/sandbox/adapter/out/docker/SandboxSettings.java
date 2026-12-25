package com.kbi.sandbox.adapter.out.docker;

import java.time.Duration;
import java.util.List;

/**
 * How sandboxes are made.
 *
 * @param scope names this runner, so two runners of one engine leave each other's sandboxes alone
 * @param images what runs in the containers
 * @param limits what a container may use
 * @param mirrorContainer the library mirror, which joins each sandbox's network as "mirror"
 * @param mirrorUrl the mirror as a build sees it
 * @param buildCommand the script that builds the project in /tmp/work
 * @param testCommand the script that tests what was built from outside
 * @param artifact the file, below the project, that the first container hands to the second
 */
public record SandboxSettings(
    String scope,
    Images images,
    Limits limits,
    String mirrorContainer,
    String mirrorUrl,
    String buildCommand,
    String testCommand,
    String artifact) {

  /** The images of the containers, pinned by digest. */
  public record Images(String build, String database) {}

  /**
   * What one container may use.
   *
   * @param runtime the container runtime, for example runsc; empty for the engine's default
   */
  public record Limits(
      String runtime, long memoryBytes, long nanoCpus, int processes, Duration databaseStart) {}

  /** Every image a sandbox needs. */
  List<String> needed() {
    return List.of(images.build(), images.database());
  }
}
