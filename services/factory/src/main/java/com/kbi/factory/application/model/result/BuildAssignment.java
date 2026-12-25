package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.SourceFile;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A build for the runner: the whole project and the libraries it wants.
 *
 * @param reviewRules the rules whose tests are to be mutation tested when the build passes; null
 *     when the code is not reviewed
 */
public record BuildAssignment(
    UUID buildId,
    List<SourceFile> files,
    List<String> libraries,
    @Nullable List<String> reviewRules) {

  /** Keeps its own copies. */
  public BuildAssignment {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
    reviewRules = reviewRules == null ? null : List.copyOf(reviewRules);
  }
}
