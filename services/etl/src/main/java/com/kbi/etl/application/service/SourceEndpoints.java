package com.kbi.etl.application.service;

import com.kbi.etl.application.port.out.HostInspector;
import com.kbi.etl.domain.exception.EndpointRefusedException;
import com.kbi.etl.domain.model.AllowedHosts;
import java.net.URI;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Applies the operator's list of hosts to an endpoint (PRD-015 FR-005). */
public final class SourceEndpoints {

  private final AllowedHosts allowed;
  private final HostInspector hosts;

  /** Checks against the list, looking names up with the inspector. */
  public SourceEndpoints(AllowedHosts allowed, HostInspector hosts) {
    this.allowed = allowed;
    this.hosts = hosts;
  }

  /** Refuses a host that is not on the list, or that a wildcard covers but leads inside. */
  public void check(@Nullable URI endpoint) {
    if (endpoint == null) {
      return;
    }
    String host = Objects.requireNonNull(endpoint.getHost());
    if (allowed.names(host)) {
      return;
    }
    if (!allowed.covers(host)) {
      throw new EndpointRefusedException("The host is not on the operator's list");
    }
    if (!hosts.isPublic(host)) {
      throw new EndpointRefusedException("The host leads to a private address or to none");
    }
  }
}
