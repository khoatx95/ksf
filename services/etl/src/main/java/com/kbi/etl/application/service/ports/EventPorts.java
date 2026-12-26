package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.EventDocuments;
import com.kbi.etl.application.port.out.EventLog;
import com.kbi.etl.application.port.out.EventMetrics;
import com.kbi.etl.application.port.out.EventSources;
import com.kbi.etl.application.port.out.MessageSignatures;
import com.kbi.etl.application.port.out.RequestRates;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.TraceContext;

/** What the ingestion of events needs. */
public record EventPorts(
    EventSources sources,
    SecretStore secrets,
    MessageSignatures signatures,
    EventDocuments documents,
    RequestRates rates,
    EventLog log,
    EventMetrics metrics,
    TraceContext traces) {}
