package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;

/** The business metrics of the stream processor. */
public interface StreamMetrics {

  /** An event was cleaned, this long after it was received. */
  void processed(DatasetName dataset, Duration delay);

  /** A change of a row was cleaned, this long after its database committed it. */
  void changed(DatasetName dataset, String operation, Duration lag);

  /** An event was dropped because its ID was there before. */
  void repeated(DatasetName dataset);

  /** An event was set aside. */
  void deadLettered(DatasetName dataset, String code);

  /** A clean event has a key that its reference dataset does not know. */
  void referenceMissing(DatasetName dataset);
}
