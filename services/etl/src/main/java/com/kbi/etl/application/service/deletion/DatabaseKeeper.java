package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import java.time.Duration;
import java.time.Instant;

/** Deletes old requests from the database of the service, which has no data of datasets. */
public final class DatabaseKeeper implements StoreKeeper {

  /** As long as the audit trail (NFR-003). */
  private static final Duration RETENTION = Duration.ofDays(365);

  private final ErasureStore requests;

  /** Keeps the requests in order. */
  public DatabaseKeeper(ErasureStore requests) {
    this.requests = requests;
  }

  @Override
  public String store() {
    return "service-database";
  }

  @Override
  public long expire(Instant now, boolean isDeleting) {
    return requests.expire(now.minus(RETENTION), isDeleting);
  }

  /** The request itself forgets the person when it is complete. */
  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    return new Erased(0, true);
  }
}
