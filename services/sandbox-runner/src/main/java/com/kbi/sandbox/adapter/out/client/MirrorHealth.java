package com.kbi.sandbox.adapter.out.client;

import com.kbi.sandbox.application.port.out.LibraryMirror;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/** Whether the library mirror answers. */
public final class MirrorHealth implements HealthIndicator {

  private final LibraryMirror mirror;

  /** Asks the mirror. */
  public MirrorHealth(LibraryMirror mirror) {
    this.mirror = mirror;
  }

  @Override
  public Health health() {
    return (mirror.reachable() ? Health.up() : Health.down()).build();
  }
}
