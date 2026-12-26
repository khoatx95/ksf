package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.PublishedDataset;
import java.util.List;

/** Tells which datasets are published. */
@FunctionalInterface
public interface PublishedCatalog {

  /** All of them by name. */
  List<PublishedDataset> datasets();
}
