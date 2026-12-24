package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ApiTestGenerator;
import com.kbi.factory.application.port.out.ScaffoldMetrics;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.StarterLibrary;
import com.kbi.factory.application.port.out.SubmissionReader;

/** What scaffolding reads and writes. */
public record ScaffoldPorts(
    StarterLibrary starters,
    ApiTestGenerator tests,
    SubmissionReader submissions,
    ScaffoldStore store,
    ScaffoldMetrics metrics) {}
