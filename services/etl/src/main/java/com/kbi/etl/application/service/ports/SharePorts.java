package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.AccessLog;
import com.kbi.etl.application.port.out.RecipientAccess;
import com.kbi.etl.application.port.out.ShareMetrics;
import com.kbi.etl.application.port.out.ShareStore;

/** What the shares need. */
public record SharePorts(
    ShareStore store, RecipientAccess recipients, AccessLog accesses, ShareMetrics metrics) {}
