package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ContractComparer;
import com.kbi.factory.application.port.out.DecisionMetrics;
import com.kbi.factory.application.port.out.DecisionStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;

/** What the review and decision use cases read and store. */
public record DecisionPorts(
    DecisionStore store,
    SubmissionReader versions,
    SubmissionChecker checker,
    ContractComparer comparer,
    DecisionMetrics metrics) {}
