package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Replay;
import java.util.Optional;

/** Remembers which dead letters were replayed. */
public interface ReplayStore {

  /** The replay of a letter. */
  Optional<Replay> find(DeadLetter letter);

  /**
   * Stores the replay and its audit event, and sends the event in the same transaction, so a letter
   * that could not be sent is not marked as replayed. False when it was replayed before.
   */
  boolean record(Replay replay, AuditEvent event, Runnable send);
}
