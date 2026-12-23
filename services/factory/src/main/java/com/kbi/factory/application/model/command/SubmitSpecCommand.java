package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/**
 * A spec the claim holder of a run submits, as the JSON it sent.
 *
 * @param requestId chosen by the agent; the same ID again returns the first result
 */
public record SubmitSpecCommand(RunId runId, ClaimId claimId, UUID requestId, String spec) {}
