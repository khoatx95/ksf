package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.ReturnMetrics;
import com.kbi.factory.application.port.out.ScaffoldStore;

/** What keeping runs on the latest {@code main} needs. */
public record ProductPorts(
    GitHost git,
    ProjectStore projects,
    MainStore main,
    CodeStore code,
    ScaffoldStore scaffolds,
    ContentDigester digester,
    ReturnMetrics metrics) {}
