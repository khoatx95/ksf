package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.LiveView;
import java.util.List;

/** Reads the live board of a dataset. */
public interface ReadLiveBoardUseCase {

  /** The names of the datasets with a board, in order. */
  List<String> boards();

  /** The board as it is now. */
  LiveView read(Caller caller, String dataset);
}
