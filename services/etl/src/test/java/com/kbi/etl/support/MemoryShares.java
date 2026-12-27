package com.kbi.etl.support;

import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.application.port.out.AccessLog;
import com.kbi.etl.application.port.out.RecipientAccess;
import com.kbi.etl.application.port.out.ShareStore;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SharePorts;
import com.kbi.etl.domain.exception.RecipientsUnavailableException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Shares and rights in memory. */
public final class MemoryShares implements ShareStore, RecipientAccess, AccessLog {

  public final Map<String, ShareState> states = new TreeMap<>();
  public final Map<String, Set<String>> rights = new HashMap<>();
  public final Set<String> clients = new HashSet<>();
  public final List<Integer> measured = new ArrayList<>();
  public @Nullable String unreachable;
  public Runnable onAllow = () -> {};

  /** The ports of the shares; all are here. */
  public SharePorts ports() {
    return new SharePorts(
        this,
        this,
        this,
        (active, revoked, failed) -> {
          measured.clear();
          measured.addAll(List.of(active, revoked, failed));
        });
  }

  /** A trail that keeps nothing, at the time. */
  public AuditPorts audit(Instant now) {
    return new AuditPorts(
        new NoAudit(), event -> {}, () -> "trace", Clock.fixed(now, ZoneOffset.UTC));
  }

  @Override
  public List<ShareState> list() {
    return List.copyOf(states.values());
  }

  @Override
  public List<DataAccess> list(Share share, int limit, @Nullable String before) {
    return List.of();
  }

  @Override
  public void save(Share share, Instant now) {
    states.merge(
        share.name(),
        new ShareState(share, null),
        (before, after) -> new ShareState(share, before.revokedAt()));
  }

  @Override
  public boolean revoke(String name, AuditEvent event) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean allow(String client, Set<DatasetName> datasets) {
    onAllow.run();
    if (client.equals(unreachable)) {
      throw new RecipientsUnavailableException(new IllegalStateException("down"));
    }
    if (clients.contains(client)) {
      rights.put(client, datasets.stream().map(DatasetName::value).collect(Collectors.toSet()));
      return true;
    }
    return false;
  }

  @Override
  public void add(String client, DatasetName dataset, int records, Instant at) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String position(DataAccess access) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void forget(Instant before) {
    // Nothing is remembered.
  }
}
