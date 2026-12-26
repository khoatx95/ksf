package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.HostInspector;
import com.kbi.etl.application.port.out.ScheduleCalendar;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceMetrics;
import com.kbi.etl.application.port.out.SourceStore;

/** What the registry needs besides the audit trail. */
public record SourcePorts(
    SourceStore sources,
    SecretStore secrets,
    HostInspector hosts,
    ScheduleCalendar calendar,
    SourceMetrics metrics) {}
