package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.domain.model.Source;

/** Lists the sources. */
public interface ListSourcesUseCase {

  /** The current versions, in name order. */
  Page<Source> list(Caller caller, PageQuery query);
}
