package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import java.time.Instant;

/** Deletes from one of the stores that {@code stores.yaml} declares (PRD-023 FR-008). */
public interface StoreKeeper {

  /**
   * What a search did.
   *
   * @param records how many records of the person it found
   * @param isClean whether there is nothing of the person left, as far as anybody can tell
   */
  record Erased(long records, boolean isClean) {}

  /** The name of the store. */
  String store();

  /** How many records are older than their retention; deletes them if asked to. */
  long expire(Instant now, boolean isDeleting);

  /** Looks for the person; deletes what it finds if asked to. */
  Erased erase(ErasureTask task, boolean isDeleting);
}
