package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.StorageMetrics;

/** What the input use cases store and compute. */
public record InputPorts(InputStore inputs, ContentDigester digester, StorageMetrics metrics) {}
