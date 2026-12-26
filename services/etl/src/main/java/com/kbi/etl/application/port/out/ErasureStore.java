package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.ErasureRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Keeps requests to erase a person. */
public interface ErasureStore {

  /** Adds a request with its audit event; a conflict while one for the same person is open. */
  void insert(ErasureTask task, AuditEvent event);

  /** One request. */
  Optional<ErasureRequest> find(UUID id);

  /** The requests before the position, the latest first. */
  List<ErasureRequest> list(int limit, @Nullable String before);

  /** The place of a request in the list. */
  String position(ErasureRequest request);

  /**
   * An open request that nobody worked on since the time; it counts as worked on from now on, so
   * that two instances do not take the same one.
   */
  Optional<ErasureTask> take(Instant since, Instant now);

  /** Stores what a search did in the stores. */
  void record(UUID id, List<ErasureRequest.Result> results);

  /** Ends a request and forgets the person, with the audit event. */
  void complete(UUID id, Instant at, AuditEvent event);

  /** When the oldest open request was made. */
  Optional<Instant> oldestOpen();

  /** How many requests were complete before the time; removes them if asked to. */
  long expire(Instant before, boolean isDeleting);
}
