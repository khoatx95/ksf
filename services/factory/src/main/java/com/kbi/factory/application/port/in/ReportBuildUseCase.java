package com.kbi.factory.application.port.in;

import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.ScanReport;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Takes the sandbox runner's verdict on a build. */
public interface ReportBuildUseCase {

  /**
   * Records the result of a build that the runner holds, with what its review found when the build
   * asked for one (PRD-010).
   */
  void report(UUID buildId, BuildResult result, @Nullable ScanReport scan);
}
