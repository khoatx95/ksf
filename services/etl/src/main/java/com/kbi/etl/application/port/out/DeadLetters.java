package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The topics with the events that were set aside. */
public interface DeadLetters {

  /** At most {@code limit} letters before the offset, or the last ones; newest first. */
  List<DeadLetter> before(DatasetName dataset, @Nullable Long offset, int limit);

  /** The letter at the offset, as long as Kafka keeps it. */
  Optional<DeadLetter> find(DatasetName dataset, long offset);
}
