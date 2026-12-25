package com.kbi.sandbox.domain.model;

/** How one container of a build ended. */
public record PhaseResult(int exitCode, boolean timedOut, boolean outOfMemory, String log) {

  /** Whether the container did all it had to. */
  public boolean succeeded() {
    return exitCode == 0 && !timedOut && !outOfMemory;
  }
}
