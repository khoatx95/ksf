package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;

/** Reads the schema of a source. */
public interface ReadSchemaUseCase {

  /** The latest version. */
  SourceSchema readSchema(Caller caller, SourceName source);
}
