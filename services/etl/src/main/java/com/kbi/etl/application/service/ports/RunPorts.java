package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.CursorStore;
import com.kbi.etl.application.port.out.JobStore;
import com.kbi.etl.application.port.out.RunMetrics;
import com.kbi.etl.application.port.out.RunQueue;
import com.kbi.etl.application.port.out.RunStore;
import com.kbi.etl.application.port.out.ScheduleCalendar;
import com.kbi.etl.application.port.out.ScheduleStore;

/** What the orchestrator needs besides the audit trail. */
public record RunPorts(
    JobStore jobs,
    RunStore runs,
    RunQueue queue,
    ScheduleStore schedules,
    CursorStore cursors,
    ScheduleCalendar calendar,
    RunMetrics metrics) {}
