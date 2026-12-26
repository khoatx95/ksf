package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.ExtractionDocuments;
import com.kbi.etl.application.port.out.RecordSchemas;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SourceStore;

/** What tells the transforms which runs there are and what their records look like. */
public record LoadPorts(
    SourceStore sources,
    SchemaStore schemas,
    ExtractionDocuments documents,
    RecordSchemas recordSchemas) {}
