package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;

/** Registers a source under a new name. */
public record RegisterSourceCommand(SourceName name, SourceDefinition definition) {}
