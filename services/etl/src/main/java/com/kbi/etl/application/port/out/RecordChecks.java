package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.SourceSchema;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Checks records against JSON Schemas. */
public interface RecordChecks {

  /** Why the document cannot be a schema; empty when it can. */
  Optional<String> refusal(String schema);

  /** The check of one schema, which gives the violated rules of a record without its values. */
  Function<String, List<String>> of(SourceSchema schema);
}
