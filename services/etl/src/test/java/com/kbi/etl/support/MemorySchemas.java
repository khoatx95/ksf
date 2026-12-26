package com.kbi.etl.support;

import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Schemas without a database. */
final class MemorySchemas implements SchemaStore {

  private final List<SourceSchema> schemas = new ArrayList<>();

  void put(SourceSchema schema) {
    schemas.add(schema);
  }

  @Override
  public Optional<SourceSchema> latest(SourceName source) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<SourceSchema> find(SourceName source, int version) {
    return schemas.stream()
        .filter(schema -> schema.source().equals(source) && schema.version() == version)
        .findFirst();
  }

  @Override
  public void insert(SourceSchema schema, AuditEvent event) {
    throw new UnsupportedOperationException();
  }
}
