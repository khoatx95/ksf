package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.ReplayedLetter;
import com.kbi.etl.domain.model.DatasetName;

/** Shows operators what was set aside. */
public interface ReadDeadLettersUseCase {

  /** The dead letters of a dataset, newest first. */
  Page<ReplayedLetter> list(Caller caller, DatasetName dataset, PageQuery page);

  /** One dead letter. */
  ReplayedLetter read(Caller caller, DatasetName dataset, long offset);
}
