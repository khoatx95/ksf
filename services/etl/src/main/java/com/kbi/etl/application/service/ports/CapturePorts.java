package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.CaptureMetrics;
import com.kbi.etl.application.port.out.Captures;
import com.kbi.etl.application.port.out.Connectors;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceDatabase;
import com.kbi.etl.application.port.out.SourceStore;

/** What the capture of databases and partner streams needs. */
public record CapturePorts(
    SourceStore sources,
    SecretStore secrets,
    Captures captures,
    Connectors connectors,
    SourceDatabase database,
    CaptureMetrics metrics) {}
