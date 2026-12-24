package com.kbi.factory.domain.model;

import java.time.Instant;

/** One person's approval of one design version. */
public record Approval(String approver, Instant at) {}
