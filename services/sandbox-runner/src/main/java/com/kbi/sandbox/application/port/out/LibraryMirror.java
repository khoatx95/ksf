package com.kbi.sandbox.application.port.out;

import com.kbi.sandbox.domain.model.Library;
import java.util.List;

/** The only source of libraries of a build. */
public interface LibraryMirror {

  /**
   * The coordinates of those libraries that the mirror does not have. Fails with {@code
   * SandboxUnavailableException} when the mirror cannot say.
   */
  List<String> missing(List<Library> libraries);

  /** Whether the mirror answers at all. */
  boolean reachable();
}
