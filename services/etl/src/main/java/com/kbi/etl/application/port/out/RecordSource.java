package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.query.SourcePageQuery;
import com.kbi.etl.application.model.result.SourcePage;

/** Reads sources that answer with pages of records. */
public interface RecordSource {

  /**
   * One page, within the rate that the source allows. Waits when the source asks for it, and
   * refuses with a StepFailedException when it does not answer after some attempts.
   */
  SourcePage read(SourcePageQuery query);
}
