package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.SuperviseCapturesUseCase;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Supervises the connectors now and then, as Kafka Connect or a source may be away. */
public class CaptureSupervisor {

  private static final Logger LOG = LoggerFactory.getLogger(CaptureSupervisor.class);

  private final SuperviseCapturesUseCase captures;
  private final BooleanSupplier areTopicsReady;

  /**
   * Supervises with the use case.
   *
   * @param areTopicsReady whether the connectors find their topics; they would create them
   *     otherwise, with other settings than the contract has
   */
  public CaptureSupervisor(SuperviseCapturesUseCase captures, BooleanSupplier areTopicsReady) {
    this.captures = captures;
    this.areTopicsReady = areTopicsReady;
  }

  /** A source that was registered or changed is captured after the next round. */
  @Scheduled(fixedDelayString = "${etl.change-capture.check-interval}")
  public void check() {
    if (!areTopicsReady.getAsBoolean()) {
      return;
    }
    try {
      captures.supervise();
    } catch (RuntimeException e) {
      LOG.warn("The connectors cannot be supervised: {}", e.getMessage());
    }
  }
}
