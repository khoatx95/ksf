package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.BuildMetrics;
import com.kbi.factory.application.port.out.BuildQueue;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.ScaffoldStore;

/** What building code needs. */
public record BuildPorts(
    BuildStore builds,
    BuildQueue queue,
    CodeStore code,
    ScaffoldStore scaffolds,
    BuildMetrics metrics) {}
