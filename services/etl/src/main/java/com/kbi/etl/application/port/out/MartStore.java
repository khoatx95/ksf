package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.model.result.MartState;
import java.time.Instant;
import java.util.List;

/** Remembers when each mart was published. */
public interface MartStore {

  /** Stores what a build says. Marts that it does not name are gone. */
  void record(List<MartResult> results, Instant at);

  /** All marts by name. */
  List<MartState> list();
}
