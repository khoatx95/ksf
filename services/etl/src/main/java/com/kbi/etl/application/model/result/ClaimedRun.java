package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Run;
import java.util.UUID;

/** A run and the lease under which this worker holds it. */
public record ClaimedRun(Run run, UUID lease) {}
