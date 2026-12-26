package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.ExtractionDocuments;
import com.kbi.etl.application.port.out.ExtractionMetrics;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.RecordSource;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SourceStore;

/** What the extractor needs. */
public record ExtractionPorts(
    SourceStore sources,
    SchemaStore schemas,
    RecordSource records,
    RecordChecks checks,
    LakeStore lake,
    ExtractionDocuments documents,
    ExtractionMetrics metrics) {}
