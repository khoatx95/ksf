package com.kbi.factory.application.port.in;

import com.kbi.factory.domain.model.BuildResult;
import java.util.UUID;

/** Takes the sandbox runner's verdict on a build. */
public interface ReportBuildUseCase {

  /** Records the result of a build that the runner holds. */
  void report(UUID buildId, BuildResult result);
}
