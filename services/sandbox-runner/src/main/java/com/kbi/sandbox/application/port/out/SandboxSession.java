package com.kbi.sandbox.application.port.out;

import com.kbi.sandbox.domain.model.MutationResult;
import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.ScanResult;
import java.time.Duration;
import java.util.List;

/** One build's sandbox. */
public interface SandboxSession extends AutoCloseable {

  /** Compiles the project, runs its own tests and packages it, in a new container. */
  PhaseResult build(List<ProjectFile> files, Duration limit);

  /**
   * Runs the API tests against what {@link #build} packaged, in another new container that gets the
   * files as they were given: nothing the first one changed reaches it.
   */
  PhaseResult test(List<ProjectFile> files, Duration limit);

  /**
   * Looks for secrets and security defects in the files as they were given, each scanner in a new
   * container without a network. The project's own code does not run.
   */
  ScanResult scan(List<ProjectFile> files, Duration limit);

  /**
   * Mutation tests the code, in a new container, once for each rule with only the tests tagged with
   * it.
   */
  MutationResult mutate(List<ProjectFile> files, List<String> rules, Duration limit);

  @Override
  void close();
}
