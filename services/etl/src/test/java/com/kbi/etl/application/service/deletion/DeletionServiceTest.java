package com.kbi.etl.application.service.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.adapter.out.metrics.MicrometerDeletionMetrics;
import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.OperationNotPermittedException;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.ErasureRequest.Result;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.support.Lakehouse;
import com.kbi.etl.support.MemoryErasures;
import com.kbi.etl.support.MutableClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PRD-023: the jobs that delete")
class DeletionServiceTest {

  private static final Caller ADMIN = new Caller("admin", Set.of(Role.ADMINISTRATOR));
  private static final Person PERSON = new Person("customer", "c-7");

  private final MutableClock clock = new MutableClock();
  private final MemoryErasures requests = new MemoryErasures();
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final AuditPorts audit = Lakehouse.audit(clock);
  private final Store first = new Store("first");
  private final Store second = new Store("second");

  /** A store with some records of the person. */
  private static final class Store implements StoreKeeper {

    private final String name;
    private long records = 2;
    private boolean isBroken;
    private boolean isPending;

    Store(String name) {
      this.name = name;
    }

    @Override
    public String store() {
      return name;
    }

    @Override
    public long expire(Instant now, boolean isDeleting) {
      return erase(null, isDeleting).records();
    }

    @Override
    public Erased erase(@Nullable ErasureTask task, boolean isDeleting) {
      if (isBroken) {
        throw new IllegalStateException("broken");
      }
      long found = records;
      records = isDeleting ? 0 : records;
      return new Erased(found, found == 0 && !isPending);
    }
  }

  private DeletionService service(boolean isDeleting) {
    return new DeletionService(
        Set.of("first", "second"),
        List.of(first, second),
        requests,
        new MicrometerDeletionMetrics(meters),
        audit,
        new DeletionService.Settings(isDeleting, Duration.ofDays(1)));
  }

  private ErasureRequest requested() throws IOException {
    LakeDesign design = new Lakehouse(Path.of("unused")).ports.design();
    return new ErasureService(requests, design, audit).request(ADMIN, PERSON);
  }

  private ErasureRequest read(ErasureRequest request) {
    return requests.find(request.id()).orElseThrow();
  }

  @Test
  @DisplayName("FR-007: a request is complete when a search finds nothing in any store")
  void searchesUntilNothingIsFound() throws IOException {
    final ErasureRequest request = requested();
    DeletionService service = service(true);
    second.isPending = true;

    service.erase();
    assertThat(read(request).results()).extracting(Result::erased).containsExactly(2L, 2L);
    // Not before a day is over.
    service.erase();
    assertThat(read(request).results()).extracting(Result::erased).containsExactly(2L, 2L);
    clock.advance(Duration.ofDays(1));
    service.erase();
    assertThat(read(request).completedAt()).isNull();
    assertThat(meters.get("kbi.etl.quality.erasure-age").gauge().value()).isBetween(86400d, 86500d);

    second.isPending = false;
    clock.advance(Duration.ofDays(1));
    service.erase();
    assertThat(read(request).completedAt()).isNotNull();
    assertThat(meters.get("kbi.etl.quality.erasures-completed").counter().count()).isEqualTo(1);
    assertThat(meters.get("kbi.etl.quality.erasure-age").gauge().value()).isZero();
  }

  @Test
  @DisplayName("Rollout: while the deletion only reports, a request does not become complete")
  void onlyReports() throws IOException {
    final ErasureRequest request = requested();
    first.records = 0;
    second.records = 0;
    service(false).erase();
    assertThat(read(request).completedAt()).isNull();

    first.records = 3;
    service(false).expire();
    assertThat(first.records).isEqualTo(3);
    assertThat(
            meters
                .get("kbi.etl.quality.records-expired")
                .tags("store.name", "first", "outcome", "reported")
                .counter()
                .count())
        .isEqualTo(3);
  }

  @Test
  @DisplayName("FR-006: a store that fails is shown, and the others are cleaned")
  void goesOnAfterFailure() throws IOException {
    final ErasureRequest request = requested();
    first.isBroken = true;
    DeletionService service = service(true);

    service.expire();
    assertThat(second.records).isZero();
    assertThat(failed("first")).isEqualTo(1);
    assertThat(failed("second")).isZero();
    service.erase();
    assertThat(read(request).completedAt()).isNull();

    first.isBroken = false;
    service.expire();
    assertThat(failed("first")).isZero();
  }

  private double failed(String store) {
    return meters.get("kbi.etl.quality.deletion-failed").tag("store.name", store).gauge().value();
  }

  @Test
  @DisplayName("AC-006: a store that is declared without a job stops the service at its start")
  void refusesStoreWithoutJob() {
    assertThatThrownBy(() ->
            new DeletionService(
                Set.of("first", "second", "third"),
                List.of(first, second),
                requests,
                new MicrometerDeletionMetrics(meters),
                audit,
                new DeletionService.Settings(true, Duration.ofDays(1))))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("third");
  }

  @Test
  @DisplayName("FR-007: only administrators ask, and only for persons that a dataset has")
  void refusesOtherRequests() throws IOException {
    LakeDesign design = new Lakehouse(Path.of("unused")).ports.design();
    ErasureService service = new ErasureService(requests, design, audit);

    assertThatThrownBy(() -> service.request(Lakehouse.operator(), PERSON))
        .isInstanceOf(OperationNotPermittedException.class);
    assertThatThrownBy(() -> service.request(ADMIN, new Person("robot", "7")))
        .isInstanceOf(InvalidRequestException.class);
    for (String identifier : List.of("", "o'clock", "a\"b", "a\\b", "a b", "a".repeat(201))) {
      assertThatThrownBy(() -> new Person("customer", identifier))
          .isInstanceOf(InvalidRequestException.class);
    }
  }
}
