package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A call of an agent: it extends the unexpired claims of the person in the project that belong to
 * the agent's sign-in session or have the presented claim ID.
 */
public record ClaimRenewalCommand(
    ProjectId projectId,
    String holder,
    String session,
    @Nullable ClaimId claimId,
    Instant now,
    Instant until) {}
