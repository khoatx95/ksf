package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.application.port.out.TraceContext;
import java.time.Clock;

/** What a use case needs to record a change. */
public record AuditPorts(AuditJournal journal, TraceContext traces, Clock clock) {}
