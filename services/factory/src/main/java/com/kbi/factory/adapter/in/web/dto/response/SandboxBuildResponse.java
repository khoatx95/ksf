package com.kbi.factory.adapter.in.web.dto.response;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A build for the sandbox runner; {@code review} only when a passing build is to be reviewed. */
public record SandboxBuildResponse(
    UUID buildId, List<File> files, List<String> libraries, @Nullable Review review) {

  /** Keeps its own copies. */
  public SandboxBuildResponse {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
  }

  /** What the review needs: the rules whose tests are mutation tested. */
  public record Review(List<String> rules) {

    /** Keeps its own copy. */
    public Review {
      rules = List.copyOf(rules);
    }
  }

  /** One file of the project. */
  public record File(String path, String text) {}
}
