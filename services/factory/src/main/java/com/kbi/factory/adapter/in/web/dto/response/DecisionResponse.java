package com.kbi.factory.adapter.in.web.dto.response;

/** The run after a decision, with its approvals. */
public record DecisionResponse(RunResponse run, int approvals, int requiredApprovals) {}
