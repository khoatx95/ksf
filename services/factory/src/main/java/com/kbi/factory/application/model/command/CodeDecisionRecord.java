package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;

/**
 * One confirmed decision on a code version with its evidence.
 *
 * @param designWrong whether a rejection says that the design, not the code, is wrong
 */
public record CodeDecisionRecord(
    DecisionBinding binding,
    ProjectId projectId,
    int codeVersion,
    boolean designWrong,
    String decidedBy,
    Instant decidedAt,
    PasskeyAssertion assertion,
    Content publicKey) {}
