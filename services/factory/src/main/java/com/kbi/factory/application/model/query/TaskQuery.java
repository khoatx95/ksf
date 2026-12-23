package com.kbi.factory.application.model.query;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.RunId;
import org.jspecify.annotations.Nullable;

/**
 * Which task an agent asks for: the named run, else the run of the presented claim, else the oldest
 * run that waits for an agent.
 */
public record TaskQuery(@Nullable RunId runId, @Nullable ClaimId claimId) {}
