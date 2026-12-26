package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;

/** Replaces the definition of a source; {@code version} is the version the caller read. */
public record ChangeSourceCommand(SourceName name, int version, SourceDefinition definition) {}
