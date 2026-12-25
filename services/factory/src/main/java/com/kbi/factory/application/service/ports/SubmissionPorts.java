package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.port.out.SubmissionStore;

/** What the submission use cases need besides the runs. */
public record SubmissionPorts(
    SubmissionStore store,
    SubmissionReader versions,
    SubmissionChecker checker,
    ContentDigester digester,
    SubmissionMetrics metrics,
    ScaffoldStore scaffolds,
    MainStore main) {}
