package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.application.port.out.StorageMetrics;

/** What the artifact use cases store and compute. */
public record ArtifactPorts(
    ArtifactStore artifacts,
    ContentStore contents,
    ContentDigester digester,
    StorageMetrics metrics) {}
