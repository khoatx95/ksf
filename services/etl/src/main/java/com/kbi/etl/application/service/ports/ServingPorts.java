package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.AccessLog;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.PublishedCatalog;
import com.kbi.etl.application.port.out.PublishedRows;
import com.kbi.etl.application.port.out.ServingMetrics;

/** What the data API needs. */
public record ServingPorts(
    PublishedCatalog catalog,
    PublishedRows rows,
    MartStore marts,
    AccessLog accesses,
    ServingMetrics metrics) {}
