package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListInputsQuery;
import com.kbi.factory.application.model.result.InputPage;

/** Lists the input versions of a project the caller belongs to. */
public interface ListInputsUseCase {

  /** One page of versions in number order. */
  InputPage list(Caller caller, ListInputsQuery query);
}
