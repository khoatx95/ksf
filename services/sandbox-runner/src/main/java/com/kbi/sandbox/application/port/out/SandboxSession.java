package com.kbi.sandbox.application.port.out;

import com.kbi.sandbox.domain.model.PhaseResult;
import com.kbi.sandbox.domain.model.ProjectFile;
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

  @Override
  void close();
}
