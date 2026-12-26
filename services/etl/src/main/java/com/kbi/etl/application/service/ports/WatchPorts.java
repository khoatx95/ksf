package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.EventBacklog;
import com.kbi.etl.application.port.out.JobStore;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.QualityMetrics;
import com.kbi.etl.application.port.out.QualityStore;
import com.kbi.etl.application.port.out.RunStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;

/** What tells how the data is. */
public record WatchPorts(
    LakeDesign design,
    QualityStore quality,
    JobStore jobs,
    RunStore runs,
    SourceStore sources,
    LakeStore lake,
    TopicContract contract,
    EventBacklog backlog,
    QualityMetrics metrics) {}
