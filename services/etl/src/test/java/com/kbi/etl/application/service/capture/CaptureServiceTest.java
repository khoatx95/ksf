package com.kbi.etl.application.service.capture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.application.model.result.DatabaseReport;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.out.CaptureMetrics;
import com.kbi.etl.application.port.out.Connectors;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.ports.CapturePorts;
import com.kbi.etl.domain.exception.SourceUnavailableException;
import com.kbi.etl.domain.model.AllowedHosts;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CaptureServiceTest {

  private static final SourceName SHOP = new SourceName("shop-db");
  private static final Capture CAPTURE =
      new Capture(
          SHOP,
          SourceType.POSTGRESQL,
          List.of(
              new CapturedData(
                  "public.customers",
                  new DatasetName("customers"),
                  Map.of("id", Classification.INTERNAL),
                  Set.of())));

  private final Map<String, Boolean> connectors = new HashMap<>(Map.of("orphan", true));
  private final List<String> metrics = new ArrayList<>();
  private @Nullable Source registered = source(SourceType.POSTGRESQL, true, "db");
  private List<String> excess = List.of();
  private boolean isDatabaseUp = true;
  private boolean isConnectUp = true;

  private static Source source(SourceType type, boolean isEnabled, String host) {
    SourceDefinition definition =
        new SourceDefinition(
            type,
            URI.create((type == SourceType.MYSQL ? "mysql" : "postgresql") + "+tls://" + host),
            new DatasetName("customers"),
            null,
            "team@example.com",
            null,
            Classification.INTERNAL,
            new SecretReference("etl/captures/shop-db"),
            Map.of(),
            isEnabled);
    return new Source(SHOP, 1, definition, Instant.EPOCH, "admin");
  }

  private void supervise(boolean isEnabled) {
    metrics.clear();
    new CaptureService(
            new CapturePorts(
                new OneSource(),
                reference -> new Secret(Map.of(), 1, Instant.EPOCH),
                () -> List.of(CAPTURE),
                new FakeConnectors(),
                (source, capture, credential) -> {
                  if (!isDatabaseUp) {
                    throw new SourceUnavailableException("away", null);
                  }
                  return new DatabaseReport(7, excess);
                },
                new RecordedMetrics()),
            new SourceEndpoints(new AllowedHosts(List.of("db")), host -> true),
            isEnabled)
        .supervise();
  }

  @Test
  void runsTheConnectorAndStopsOrphans() {
    supervise(true);
    assertThat(connectors).isEqualTo(Map.of("shop-db", true, "orphan", false));
    assertThat(metrics).containsExactly("retained 7", "down false");
  }

  @Test
  void stopsWithoutTheFlagAndStillWatchesTheSlot() {
    supervise(true);
    supervise(false);
    assertThat(connectors).containsEntry("shop-db", false);
    assertThat(metrics).containsExactly("retained 7", "down false");
  }

  @Test
  void stopsForSourcesThatAreGoneOrChanged() {
    supervise(true);
    registered = source(SourceType.POSTGRESQL, false, "db");
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", false);

    connectors.put("shop-db", true);
    registered = source(SourceType.MYSQL, true, "db");
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", false);

    connectors.put("shop-db", true);
    registered = null;
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", false);
  }

  @Test
  void refusesUsersWithTooManyRightsAndForeignHosts() {
    excess = List.of("reads public.salaries");
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", false);
    assertThat(metrics).containsExactly("retained 7", "down true");

    excess = List.of();
    registered = source(SourceType.POSTGRESQL, true, "elsewhere");
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", false);
    assertThat(metrics).containsExactly("down true");
  }

  @Test
  void leavesTheConnectorAloneWhileItsDatabaseIsAway() {
    supervise(true);
    isDatabaseUp = false;
    supervise(true);
    assertThat(connectors).containsEntry("shop-db", true);
    assertThat(metrics).containsExactly("down false");
  }

  @Test
  @DisplayName("PRD-020 NFR-002: the slot is measured when Kafka Connect does not answer")
  void watchesTheSlotWithoutConnect() {
    isConnectUp = false;
    assertThatThrownBy(() -> supervise(true)).isInstanceOf(IllegalStateException.class);
    assertThat(metrics).containsExactly("retained 7", "down true");
  }

  private final class FakeConnectors implements Connectors {

    private void answer() {
      if (!isConnectUp) {
        throw new IllegalStateException("away");
      }
    }

    @Override
    public Set<String> names() {
      answer();
      return connectors.keySet();
    }

    @Override
    public void run(Source source, Capture capture) {
      answer();
      connectors.put(source.name().value(), true);
    }

    @Override
    public void stop(String name) {
      answer();
      connectors.put(name, false);
    }

    @Override
    public boolean isRunning(String name) {
      answer();
      return connectors.getOrDefault(name, false);
    }
  }

  private final class RecordedMetrics implements CaptureMetrics {

    @Override
    public void down(SourceName source, boolean isDown) {
      metrics.add("down " + isDown);
    }

    @Override
    public void retained(SourceName source, long bytes) {
      metrics.add("retained " + bytes);
    }
  }

  /** A store with the registered source, which the service only looks up. */
  private final class OneSource implements SourceStore {

    @Override
    public Optional<Source> find(SourceName name) {
      return Optional.ofNullable(registered);
    }

    @Override
    public void insert(Source source, AuditEvent event) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void update(Source source, AuditEvent event) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Source> findVersion(SourceName name, int version) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<Source> list(int limit, @Nullable String after) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<Source> enabled(SourceType type) {
      throw new UnsupportedOperationException();
    }
  }
}
