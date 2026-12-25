package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/** Whether the engine answers. */
public final class DockerHealth implements HealthIndicator {

  private final DockerApi docker;

  /** Asks over the API. */
  public DockerHealth(DockerApi docker) {
    this.docker = docker;
  }

  @Override
  public Health health() {
    try {
      docker.ping();
    } catch (SandboxUnavailableException e) {
      return Health.down().build();
    }
    return Health.up().build();
  }
}
