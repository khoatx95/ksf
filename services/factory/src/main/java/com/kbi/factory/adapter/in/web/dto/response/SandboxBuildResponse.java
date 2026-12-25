package com.kbi.factory.adapter.in.web.dto.response;

import java.util.List;
import java.util.UUID;

/** A build for the sandbox runner. */
public record SandboxBuildResponse(UUID buildId, List<File> files, List<String> libraries) {

  /** Keeps its own copies. */
  public SandboxBuildResponse {
    files = List.copyOf(files);
    libraries = List.copyOf(libraries);
  }

  /** One file of the project. */
  public record File(String path, String text) {}
}
