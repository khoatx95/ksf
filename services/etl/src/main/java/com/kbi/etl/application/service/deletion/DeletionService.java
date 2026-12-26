package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.in.DeleteDataUseCase;
import com.kbi.etl.application.port.out.DeletionMetrics;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.ErasureRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deletes from every store (PRD-023 FR-006, FR-007). A request to erase a person is searched for
 * once a day until a search finds nothing anywhere: Kafka forgets only with time, and until then
 * the person can come from there into the other stores again.
 */
public final class DeletionService implements DeleteDataUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(DeletionService.class);
  private static final String SERVICE = "etl";

  private final List<StoreKeeper> keepers;
  private final ErasureStore requests;
  private final DeletionMetrics metrics;
  private final AuditTrail audit;
  private final Settings settings;

  /**
   * What the configuration decides.
   *
   * @param isDeleting whether anything is deleted, and not only reported
   * @param interval how long after a search the next one follows
   */
  public record Settings(boolean isDeleting, Duration interval) {}

  /**
   * Deletes from the stores, in their order.
   *
   * @param declared the stores that hold data of datasets
   */
  public DeletionService(
      Set<String> declared,
      List<StoreKeeper> keepers,
      ErasureStore requests,
      DeletionMetrics metrics,
      AuditPorts audit,
      Settings settings) {
    Set<String> kept = keepers.stream().map(StoreKeeper::store).collect(Collectors.toSet());
    if (!kept.equals(declared)) {
      throw new IllegalStateException(
          "The stores " + declared + " are declared, but these have a job that deletes: " + kept);
    }
    this.keepers = List.copyOf(keepers);
    this.requests = requests;
    this.metrics = metrics;
    this.audit = new AuditTrail(audit);
    this.settings = settings;
  }

  @Override
  public void expire() {
    Instant now = audit.now();
    for (StoreKeeper keeper : keepers) {
      guarded(
          keeper,
          () -> {
            long records = keeper.expire(now, settings.isDeleting());
            metrics.expired(keeper.store(), records, settings.isDeleting());
            if (records > 0) {
              LOG.atInfo()
                  .addKeyValue("store.name", keeper.store())
                  .addKeyValue("record.count", records)
                  .log(
                      settings.isDeleting()
                          ? "expired data was deleted"
                          : "expired data was found");
            }
            return true;
          });
    }
  }

  /** A store that does not answer is tried again in the next round, and the others go on. */
  private boolean guarded(StoreKeeper keeper, BooleanSupplier deletion) {
    try {
      boolean result = deletion.getAsBoolean();
      metrics.failed(keeper.store(), false);
      return result;
    } catch (RuntimeException e) {
      metrics.failed(keeper.store(), true);
      LOG.atError()
          .addKeyValue("store.name", keeper.store())
          .setCause(e)
          .log("nothing was deleted from the store");
      return false;
    }
  }

  @Override
  public void erase() {
    Instant now = audit.now();
    Optional<ErasureTask> task = requests.take(now.minus(settings.interval()), now);
    while (task.isPresent()) {
      erase(task.get(), now);
      task = requests.take(now.minus(settings.interval()), now);
    }
    metrics.waiting(
        requests.oldestOpen().map(oldest -> Duration.between(oldest, now)).orElse(Duration.ZERO));
  }

  private void erase(ErasureTask task, Instant now) {
    List<ErasureRequest.Result> results = new ArrayList<>();
    boolean isClean = true;
    for (StoreKeeper keeper : keepers) {
      isClean &=
          guarded(
              keeper,
              () -> {
                Erased erased = keeper.erase(task, settings.isDeleting());
                results.add(
                    new ErasureRequest.Result(
                        keeper.store(),
                        settings.isDeleting() ? erased.records() : 0,
                        erased.isClean(),
                        now));
                return erased.isClean();
              });
    }
    ErasureRequest request = task.request();
    requests.record(request.id(), results);
    if (isClean && settings.isDeleting()) {
      AuditEvent event =
          audit.event(SERVICE, AuditAction.ERASURE_COMPLETED, "erasure/" + request.id(), now);
      requests.complete(request.id(), now, event);
      audit.published(event);
      metrics.erased();
    }
  }
}
