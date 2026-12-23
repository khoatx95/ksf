package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.RunId;

/** What the claim holder of a run cannot solve, for a person to read. */
public record ProblemReportCommand(RunId runId, ClaimId claimId, String description) {}
