package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.DatabaseReport;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.Source;

/** Asks a source database about its capture. */
public interface SourceDatabase {

  /** Signs in as the user of the connector. */
  DatabaseReport inspect(Source source, Capture capture, Secret credential);
}
