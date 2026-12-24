package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/**
 * What identifies a submission of code (PRD-008 FR-001), whether it comes whole or in parts.
 *
 * @param baseVersion the code version the changes are against; 0 for the scaffolded project
 */
public record CodeRequestCommand(RunId runId, ClaimId claimId, UUID requestId, int baseVersion) {}
