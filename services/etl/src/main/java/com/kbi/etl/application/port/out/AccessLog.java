package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Who read which dataset (PRD-026 FR-007). */
public interface AccessLog {

  /** The client got so many records. */
  void add(String client, DatasetName dataset, int records, Instant at);

  /** What the recipient of the share read of its datasets, the latest first. */
  List<DataAccess> list(Share share, int limit, @Nullable String before);

  /** The place of an entry in the list. */
  String position(DataAccess access);

  /** Forgets what is older. */
  void forget(Instant before);
}
