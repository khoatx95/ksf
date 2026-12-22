package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/**
 * A job a worker holds. The lease token changes with every claim; {@code abandoned} says that the
 * previous holder stopped responding.
 */
public record ClaimedJob(
    UUID id,
    ProjectId projectId,
    RunId runId,
    FactoryStep step,
    UUID leaseToken,
    boolean abandoned) {}
