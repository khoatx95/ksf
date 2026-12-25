package com.kbi.sandbox.adapter.in.scheduling;

import com.kbi.sandbox.application.port.in.RemoveLeftoversUseCase;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

/** At the start, destroys the sandboxes that an earlier run of the service did not. */
public class LeftoverCleanup implements ApplicationRunner {

  private static final Logger LOG = LoggerFactory.getLogger(LeftoverCleanup.class);

  private final RemoveLeftoversUseCase leftovers;

  /** Cleans through the use case. */
  public LeftoverCleanup(RemoveLeftoversUseCase leftovers) {
    this.leftovers = leftovers;
  }

  @Override
  public void run(ApplicationArguments arguments) {
    try {
      leftovers.removeLeftovers();
    } catch (SandboxUnavailableException e) {
      // The service still starts: its health shows that Docker is not there.
      LOG.atWarn().setCause(e).log("leftover sandboxes could not be removed");
    }
  }
}
