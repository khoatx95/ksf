package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.TableName;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/** Reads the state of a Delta table at a version from its log. */
final class DeltaStates {

  private final DeltaLog log;
  private final DeltaCheckpoints checkpoints;
  private final JsonMapper json;

  DeltaStates(DeltaLog log, DeltaCheckpoints checkpoints, JsonMapper json) {
    this.log = log;
    this.checkpoints = checkpoints;
    this.json = json;
  }

  /** The table at the version; empty when the log before it is gone. */
  Optional<DeltaState> at(TableName table, DeltaLog.Files files, long version) {
    DeltaState state = new DeltaState(table, json);
    Long checkpoint = files.checkpoints().floor(version);
    long next = 0;
    if (checkpoint != null) {
      state.apply(
          checkpoint,
          checkpoints
              .read(log.content(DeltaLog.key(table, checkpoint, DeltaLog.CHECKPOINT)))
              .stream());
      next = checkpoint + 1;
      if (checkpoint == version) {
        // The checkpoint does not tell when it was.
        state.apply(version, log.lines(table, version).filter(line -> line.contains("commitInfo")));
      }
    }
    for (long number = next; number <= version; number++) {
      if (!files.versions().contains(number)) {
        return Optional.empty();
      }
      state.apply(number, log.lines(table, number));
    }
    return Optional.of(state);
  }
}
