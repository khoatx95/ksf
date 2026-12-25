package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.CodeBuildEntity;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.BuildStatus;
import com.kbi.factory.domain.model.BuildTimes;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** Rows of builds to the domain. */
public final class BuildMapper {

  private BuildMapper() {}

  /** The build of a row. */
  public static CodeBuild toBuild(CodeBuildEntity row) {
    BuildStatus status = BuildStatus.valueOf(row.getBuildStatus());
    BuildResult result =
        status.isOpen()
            ? null
            : new BuildResult(
                status,
                row.getErrors().lines().toList(),
                row.getMissingLibraries().lines().toList(),
                row.getBuildLog());
    return new CodeBuild(
        row.getId(),
        new ProjectId(row.getProjectId()),
        new RunId(row.getRunId()),
        row.getVersionNumber(),
        status,
        new BuildTimes(row.getAvailableAt(), row.getClaimedAt(), row.getHeartbeatAt()),
        result);
  }
}
