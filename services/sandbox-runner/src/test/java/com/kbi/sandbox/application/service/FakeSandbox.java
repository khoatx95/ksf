package com.kbi.sandbox.application.service;

import com.kbi.sandbox.application.port.out.BuildMetrics;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A sandbox, a mirror and metrics in memory, which answer what a test sets. */
final class FakeSandbox implements Sandbox, LibraryMirror, BuildMetrics {

  PhaseResult built = new PhaseResult(0, false, false, "built ");
  PhaseResult tested = new PhaseResult(0, false, false, "tested");
  boolean reachable = true;
  @Nullable String unavailable;
  List<String> missing = List.of();
  final List<String> calls = new ArrayList<>();
  final List<BuildOutcome> measured = new ArrayList<>();

  @Override
  public SandboxSession open(UUID buildId) {
    if (unavailable != null) {
      throw new SandboxUnavailableException(unavailable);
    }
    calls.add("open");
    return new SandboxSession() {
      @Override
      public PhaseResult build(List<ProjectFile> files, Duration limit) {
        calls.add("build " + limit.toSeconds());
        return built;
      }

      @Override
      public PhaseResult test(List<ProjectFile> files, Duration limit) {
        calls.add("test");
        return tested;
      }

      @Override
      public void close() {
        calls.add("close");
      }
    };
  }

  @Override
  public void removeLeftovers() {
    calls.add("remove leftovers");
  }

  @Override
  public List<String> missing(List<Library> libraries) {
    return missing;
  }

  @Override
  public boolean reachable() {
    return reachable;
  }

  @Override
  public void built(BuildOutcome outcome, Duration took) {
    measured.add(outcome);
  }
}
