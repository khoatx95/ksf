package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.TableDetails;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableVersion;
import com.kbi.etl.domain.model.Layer;
import com.kbi.etl.domain.model.TableName;
import org.jspecify.annotations.Nullable;

/** Reads what the lake holds. */
public interface ReadTablesUseCase {

  /** The tables of a layer, in order of their names. */
  Page<TableDetails> list(Caller caller, Layer layer, PageQuery page);

  /** The versions of a table, the latest first. */
  Page<TableVersion> versions(Caller caller, TableName table, int limit, @Nullable Long before);

  /** What a version was built from, in order of the positions (PRD-023 FR-005). */
  Page<TableInput> inputs(Caller caller, TableName table, long version, PageQuery page);
}
