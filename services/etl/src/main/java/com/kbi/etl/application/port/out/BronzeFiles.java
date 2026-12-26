package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.domain.model.LakeColumn;
import java.util.List;

/** The file format of received records. */
public interface BronzeFiles {

  /** The columns of a file. */
  List<LakeColumn> columns();

  /** The records as a Parquet file. */
  byte[] write(List<BronzeRecord> records);
}
