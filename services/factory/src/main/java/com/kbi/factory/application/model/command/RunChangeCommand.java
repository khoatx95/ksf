package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunTransition;
import org.jspecify.annotations.Nullable;

/**
 * A change of a run's state, written as a whole or not at all: the new state (only if the stored
 * run still has the version before it), its history entry and audit event, the job it requires, the
 * job it finishes and the claim it grants. A change that leaves the agent's work ends its claim.
 *
 * @param onlyIfClaimExpired refuse the change when the holder renewed the claim in the meantime
 */
public record RunChangeCommand(
    Run after,
    RunTransition transition,
    AuditEvent event,
    @Nullable FactoryStep nextStep,
    @Nullable JobSettlementCommand settlement,
    @Nullable RunClaim grant,
    boolean onlyIfClaimExpired) {}
