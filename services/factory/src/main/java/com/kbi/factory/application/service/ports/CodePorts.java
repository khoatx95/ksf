package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.CodeDocumentReader;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.CodeUploadStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.port.out.SubmissionStore;

/** What taking code needs beyond the run itself. */
public record CodePorts(
    CodeStore code,
    CodeUploadStore uploads,
    CodeDocumentReader documents,
    ScaffoldStore scaffolds,
    SubmissionStore submissions,
    ContentDigester digester,
    SubmissionMetrics metrics,
    MainStore main) {}
