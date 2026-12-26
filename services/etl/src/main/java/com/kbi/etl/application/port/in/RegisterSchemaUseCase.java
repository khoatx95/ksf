package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;

/** Registers the schema of a source. */
public interface RegisterSchemaUseCase {

  /** Adds the next version. */
  SourceSchema register(Caller caller, SourceName source, String document);
}
