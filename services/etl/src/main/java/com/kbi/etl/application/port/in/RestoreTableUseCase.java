package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.TableDetails;
import com.kbi.etl.domain.model.TableName;

/** Brings back an earlier version of a table (PRD-021 FR-008). */
public interface RestoreTableUseCase {

  /** Makes the earlier version the latest one; the versions between stay readable. */
  TableDetails restore(Caller caller, TableName table, long version);
}
