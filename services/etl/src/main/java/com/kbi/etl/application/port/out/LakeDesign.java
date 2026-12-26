package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.LakeDataset;
import java.util.List;

/** The reviewed files that describe the tables (PRD-021 FR-004). */
public interface LakeDesign {

  /** All datasets that have tables. */
  List<LakeDataset> datasets();
}
