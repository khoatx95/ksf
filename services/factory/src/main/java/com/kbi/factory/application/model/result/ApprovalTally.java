package com.kbi.factory.application.model.result;

/** How many approvals count now, and whether this one was recorded or had been given before. */
public record ApprovalTally(int approvals, boolean recorded) {}
