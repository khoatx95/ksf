package com.kbi.etl.application.service.capture;

import com.kbi.etl.application.model.result.DatabaseReport;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.in.SuperviseCapturesUseCase;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.ports.CapturePorts;
import com.kbi.etl.domain.exception.EndpointRefusedException;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.exception.SourceUnavailableException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceType;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs a connector for each registered and enabled source that a reviewed file describes. */
public final class CaptureService implements SuperviseCapturesUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(CaptureService.class);

  private final CapturePorts ports;
  private final SourceEndpoints endpoints;
  private final boolean isEnabled;

  /**
   * Supervises the connectors.
   *
   * @param isEnabled the feature flag; without it every connector is stopped
   */
  public CaptureService(CapturePorts ports, SourceEndpoints endpoints, boolean isEnabled) {
    this.ports = ports;
    this.endpoints = endpoints;
    this.isEnabled = isEnabled;
  }

  @Override
  public void supervise() {
    List<Capture> captures = ports.captures().all();
    captures.forEach(capture -> guarded(capture.source().value(), () -> adjust(capture)));
    Set<String> orphans = new HashSet<>(ports.connectors().names());
    captures.forEach(capture -> orphans.remove(capture.source().value()));
    orphans.forEach(orphan -> guarded(orphan, () -> ports.connectors().stop(orphan)));
  }

  private static void guarded(String name, Runnable step) {
    try {
      step.run();
    } catch (RuntimeException e) {
      LOG.atWarn()
          .addKeyValue("source.name", name)
          .log("the capture cannot be supervised: {}", e.getMessage());
    }
  }

  private void adjust(Capture capture) {
    String name = capture.source().value();
    Optional<Source> registered =
        ports
            .sources()
            .find(capture.source())
            .filter(source -> source.definition().type() == capture.type());
    if (registered.isEmpty()) {
      ports.connectors().stop(name);
      return;
    }
    Source source = registered.get();
    boolean isWanted = isEnabled && source.definition().enabled();
    // First, and also for a stopped connector or without Kafka Connect: the slot goes on to fill
    // the
    // disk of the database then (NFR-002).
    boolean isAllowed = isAllowed(source, capture);
    boolean isRunning = false;
    try {
      if (isAllowed && isWanted) {
        ports.connectors().run(source, capture);
        isRunning = ports.connectors().isRunning(name);
      } else {
        ports.connectors().stop(name);
      }
    } finally {
      ports.metrics().down(source.name(), isWanted && !isRunning);
    }
  }

  private boolean isAllowed(Source source, Capture capture) {
    try {
      endpoints.check(source.definition().endpoint());
    } catch (EndpointRefusedException e) {
      refuse(source, String.valueOf(e.getMessage()));
      return false;
    }
    if (capture.type() != SourceType.POSTGRESQL) {
      return true;
    }
    DatabaseReport report;
    try {
      Secret credential =
          ports.secrets().read(Objects.requireNonNull(source.definition().credential()));
      report = ports.database().inspect(source, capture, credential);
    } catch (SourceUnavailableException | SecretUnavailableException e) {
      // The connector waits for its database by itself, and needs no second opinion for that.
      LOG.atWarn()
          .addKeyValue("source.name", source.name().value())
          .log("the source database cannot be asked: {}", e.getMessage());
      return ports.connectors().isRunning(source.name().value());
    }
    ports.metrics().retained(source.name(), report.retainedBytes());
    if (!report.excessRights().isEmpty()) {
      refuse(source, "its user may do too much: " + String.join(", ", report.excessRights()));
      return false;
    }
    return true;
  }

  private static void refuse(Source source, String reason) {
    LOG.atError()
        .addKeyValue("source.name", source.name().value())
        .log("the source is not captured: {}", reason);
  }
}
