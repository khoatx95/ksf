package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import java.util.Optional;

/** The schemas of the sources; no version ever changes. */
public interface SchemaStore {

  /** The latest version. */
  Optional<SourceSchema> latest(SourceName source);

  /** One version. */
  Optional<SourceSchema> find(SourceName source, int version);

  /** Adds a version; refused when it exists. */
  void insert(SourceSchema schema, AuditEvent event);
}
