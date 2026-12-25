package com.kbi.sandbox.application.service;

import com.kbi.sandbox.application.port.out.BuildMetrics;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.SandboxSession;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.domain.model.ScanResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A sandbox, a mirror and metrics in memory, which answer what a test sets. */
final class FakeSandbox implements Sandbox, LibraryMirror, BuildMetrics {

  PhaseResult built = new PhaseResult(0, false, false, "built ");
  PhaseResult tested = new PhaseResult(0, false, false, "tested");
  ScanResult scanned = new ScanResult(new PhaseResult(0, false, false, ""), List.of());
  MutationResult mutated =
      new MutationResult(
          new PhaseResult(0, false, false, ""), List.of(new RuleMutants("BR-001", 4, 3)));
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
      public ScanResult scan(List<ProjectFile> files, Duration limit) {
        calls.add("scan " + limit.toSeconds());
        return scanned;
      }

      @Override
      public MutationResult mutate(List<ProjectFile> files, List<String> rules, Duration limit) {
        calls.add("mutate " + String.join(",", rules));
        return mutated;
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
