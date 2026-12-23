package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/**
 * A design the claim holder of a run submits for one spec version.
 *
 * @param requestId chosen by the agent; the same ID again returns the first result
 */
public record SubmitDesignCommand(
    RunId runId, ClaimId claimId, UUID requestId, int specVersion, DesignDocument design) {}
