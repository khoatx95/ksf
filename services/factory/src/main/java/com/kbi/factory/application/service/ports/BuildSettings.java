package com.kbi.factory.application.service.ports;

import java.time.Duration;

/**
 * The timing of builds.
 *
 * @param pollDelay how often the step looks for the result
 * @param lostAfter how long the runner may be silent before its build counts as lost
 * @param longestBuild the longest a claimed build may take, above the runner's own limit
 * @param outageLimit outages of one code version after which a person has to look
 * @param retryDelay the pause before a build is tried again after an outage
 * @param review whether a passing build is also reviewed (PRD-010)
 * @param approval whether reviewed code then waits for a person's approval (PRD-011)
 */
public record BuildSettings(
    Duration pollDelay,
    Duration lostAfter,
    Duration longestBuild,
    int outageLimit,
    Duration retryDelay,
    boolean review,
    boolean approval) {}
