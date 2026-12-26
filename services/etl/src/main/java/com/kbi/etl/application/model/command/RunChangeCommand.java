package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A transition of a run and what must be stored with it.
 *
 * @param before the state that the change was based on
 * @param after the run as it is to be stored
 * @param lease the lease of the worker that makes the change; absent for anybody else
 * @param cursor where the cursor of the job moves to; absent when it stays
 * @param audit the event, when a person made the change
 */
public record RunChangeCommand(
    RunState before,
    Run after,
    RunTransition transition,
    @Nullable UUID lease,
    @Nullable String cursor,
    @Nullable AuditEvent audit) {}
