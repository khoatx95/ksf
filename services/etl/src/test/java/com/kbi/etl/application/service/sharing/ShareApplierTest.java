package com.kbi.etl.application.service.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import com.kbi.etl.support.MemoryShares;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PRD-026: the service gives recipients the rights of their shares")
class ShareApplierTest {

  private static final Instant NOON = Instant.parse("2026-06-01T12:00:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-01");

  private final MemoryShares memory = new MemoryShares();

  private static Share share(String name, String recipient, LocalDate end, String... datasets) {
    return new Share(
        name,
        recipient,
        Arrays.stream(datasets).map(DatasetName::new).collect(Collectors.toSet()),
        "Reports",
        "@me",
        TODAY.minusDays(10),
        end);
  }

  private void apply(Share... shares) {
    new ShareApplier(List.of(shares), memory.ports(), memory.audit(NOON)).apply();
  }

  @Test
  @DisplayName("FR-005: a recipient gets the datasets of all its shares together")
  void joinsShares() {
    memory.clients.addAll(List.of("ann", "ben"));

    apply(
        share("a", "ann", TODAY.plusDays(1), "orders-by-day"),
        share("b", "ann", TODAY.plusDays(9), "order-totals"),
        share("c", "ben", TODAY.plusDays(9), "order-totals"));

    assertThat(memory.rights)
        .containsOnly(
            Map.entry("ann", Set.of("orders-by-day", "order-totals")),
            Map.entry("ben", Set.of("order-totals")));
    assertThat(memory.measured).containsExactly(3, 0, 0);
  }

  @Test
  @DisplayName("FR-006: a share ends on its day, when it is revoked, and with its file")
  void endsShares() {
    memory.clients.add("ann");
    Share share = share("a", "ann", TODAY.plusDays(9), "orders-by-day");
    apply(share);

    apply(share("a", "ann", TODAY, "orders-by-day"));
    assertThat(memory.rights).containsEntry("ann", Set.of());

    apply(share);
    assertThat(memory.rights).containsEntry("ann", Set.of("orders-by-day"));
    apply();
    assertThat(memory.rights).containsEntry("ann", Set.of());

    memory.states.replace("a", new ShareState(share, NOON));
    apply(share);
    assertThat(memory.rights).containsEntry("ann", Set.of());
    assertThat(memory.measured).containsExactly(0, 1, 0);
  }

  @Test
  @DisplayName("NFR-002: what cannot be applied is counted, and does not hold up the others")
  void countsFailures() {
    memory.clients.addAll(List.of("ann", "ben"));
    memory.unreachable = "ann";

    apply(
        share("a", "ann", TODAY.plusDays(1), "orders-by-day"),
        share("b", "ben", TODAY.plusDays(1), "orders-by-day"),
        share("c", "nobody", TODAY.plusDays(1), "orders-by-day"));

    assertThat(memory.rights).containsOnlyKeys("ben");
    assertThat(memory.measured).containsExactly(3, 0, 2);
  }

  @Test
  @DisplayName("FR-006: a round that began before a revocation does not give the rights back")
  void waitsForRound() throws InterruptedException {
    memory.clients.add("ann");
    Share share = share("a", "ann", TODAY.plusDays(9), "orders-by-day");
    ShareApplier applier = new ShareApplier(List.of(share), memory.ports(), memory.audit(NOON));
    Thread revocation = new Thread(applier::apply);
    memory.onAllow =
        () -> {
          memory.onAllow = () -> {};
          memory.states.replace("a", new ShareState(share, NOON));
          revocation.start();
          await()
              .until(() ->
                  revocation.getState() == Thread.State.WAITING
                      || revocation.getState() == Thread.State.TERMINATED);
        };

    applier.apply();
    revocation.join();

    assertThat(memory.rights).containsEntry("ann", Set.of());
  }
}
