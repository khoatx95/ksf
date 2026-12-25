package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.CheckFailureStore;
import com.kbi.factory.application.port.out.CiHost;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.PublicationWatch;
import com.kbi.factory.application.port.out.PullRequestHost;
import com.kbi.factory.application.port.out.RunStore;

/** What following a published run needs (PRD-013). */
public record TrackingPorts(
    RunStore runs,
    PublicationWatch watch,
    CheckFailureStore failures,
    PullRequestHost pulls,
    GitHost git,
    CiHost ci) {}
