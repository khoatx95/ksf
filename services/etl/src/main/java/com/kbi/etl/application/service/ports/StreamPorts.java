package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.EventFormats;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.StreamMetrics;
import com.kbi.etl.application.port.out.TopicContract;

/** What the stream processor needs. */
public record StreamPorts(
    TopicContract contract, RecordChecks checks, EventFormats formats, StreamMetrics metrics) {}
