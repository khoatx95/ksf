package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;

/** What the run use cases store and count. */
public record RunPorts(
    RunStore runs, ClaimStore claims, JobStore jobs, InputStore inputs, RunMetrics metrics) {}
