package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.AuditJournal;
import com.kbi.etl.application.port.out.AuditStore;
import com.kbi.etl.application.port.out.TraceContext;
import java.time.Clock;

/** What the audit trail needs. */
public record AuditPorts(
    AuditStore store, AuditJournal journal, TraceContext traces, Clock clock) {}
