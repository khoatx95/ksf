package com.kbi.factory.application.model.command;

import com.kbi.factory.application.model.result.ClaimedJob;

/**
 * The end of one job; it takes effect only while the worker still holds the job's lease, so a job
 * that another worker took over applies its effect once.
 */
public record JobSettlementCommand(ClaimedJob job, boolean failed) {}
