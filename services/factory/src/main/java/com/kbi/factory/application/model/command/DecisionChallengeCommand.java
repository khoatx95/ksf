package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** Asks for the challenge that confirms one decision on one version of a run. */
public record DecisionChallengeCommand(
    ProjectId projectId, RunId runId, Decision decision, ContentDigest digest) {}
