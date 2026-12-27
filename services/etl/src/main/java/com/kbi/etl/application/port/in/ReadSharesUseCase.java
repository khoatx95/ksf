package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.ShareState;

/** Reads the shares and ends them. */
public interface ReadSharesUseCase {

  /** The shares by name. */
  Page<ShareState> list(Caller caller, PageQuery page);

  /** What the recipient of a share read, the latest first. */
  Page<DataAccess> accesses(Caller caller, String name, PageQuery page);

  /** Ends a share now and for good. */
  ShareState revoke(Caller caller, String name);
}
