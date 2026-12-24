package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;

/** The run after a decision, with how many of the needed approvals the version has. */
public record DecisionResult(Run run, int approvals, int requiredApprovals) {}
