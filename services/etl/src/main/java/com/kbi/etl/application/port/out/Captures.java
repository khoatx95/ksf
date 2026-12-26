package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.Capture;
import java.util.List;

/** The reviewed files that say what is captured. */
public interface Captures {

  /** All of them, whether their sources are registered or not. */
  List<Capture> all();
}
