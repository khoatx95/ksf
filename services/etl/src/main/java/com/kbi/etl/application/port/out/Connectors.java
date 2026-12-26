package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.Source;
import java.util.Set;

/** The connectors that read databases and partner streams. */
public interface Connectors {

  /** The names of those that were set up. */
  Set<String> names();

  /** Sets a connector up as the capture says and starts it, also after a failure. */
  void run(Source source, Capture capture);

  /** Stops a connector, which keeps its position; does nothing when there is none. */
  void stop(String name);

  /** Whether it reads its source at the moment. */
  boolean isRunning(String name);
}
