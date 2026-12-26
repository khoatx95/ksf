package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.DeadLetters;
import com.kbi.etl.application.port.out.ReplayStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;

/** What reading and replaying dead letters needs. */
public record DeadLetterPorts(
    TopicContract contract, DeadLetters letters, ReplayStore replays, SourceStore sources) {}
