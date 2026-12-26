package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.LakeColumn;
import java.util.List;

/** Reads JSON Schemas. */
public interface RecordSchemas {

  /** The columns that records of the schema have, in order. */
  List<LakeColumn> columns(String schema);

  /** The columns of the rows whose changes the schema describes. */
  List<LakeColumn> changedColumns(String schema);
}
