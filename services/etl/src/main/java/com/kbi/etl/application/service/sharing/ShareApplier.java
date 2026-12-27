package com.kbi.etl.application.service.sharing;

import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.application.port.in.ApplySharesUseCase;
import com.kbi.etl.application.service.AuditTrail;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SharePorts;
import com.kbi.etl.domain.exception.RecipientsUnavailableException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps the rights of recipients as the shares say (PRD-026 FR-005, FR-006). */
public final class ShareApplier implements ApplySharesUseCase {

  /** How long it is known who read what. */
  private static final Period REMEMBERED = Period.ofDays(400);

  private static final Logger LOG = LoggerFactory.getLogger(ShareApplier.class);

  private final List<Share> shares;
  private final SharePorts ports;
  private final AuditTrail audit;
  private final Lock round = new ReentrantLock();

  /**
   * Applies these shares; a share that was applied before and is not among them ends.
   *
   * @param shares none when the feature is off, which ends all
   */
  public ShareApplier(List<Share> shares, SharePorts ports, AuditPorts audit) {
    this.shares = List.copyOf(shares);
    this.ports = ports;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public void apply() {
    // A round that read the shares before a revocation must not end after it.
    round.lock();
    try {
      applyAll();
    } finally {
      round.unlock();
    }
  }

  private void applyAll() {
    Instant now = audit.now();
    LocalDate day = LocalDate.ofInstant(now, ZoneOffset.UTC);
    shares.forEach(share -> ports.store().save(share, now));
    Set<String> known = shares.stream().map(Share::name).collect(Collectors.toSet());
    Map<String, Set<DatasetName>> rights = new TreeMap<>();
    int active = 0;
    int revoked = 0;
    for (ShareState state : ports.store().list()) {
      Set<DatasetName> datasets =
          rights.computeIfAbsent(state.share().recipient(), recipient -> new HashSet<>());
      if (known.contains(state.share().name()) && state.isActive(day)) {
        datasets.addAll(state.share().datasets());
        active++;
      }
      revoked += state.revokedAt() == null ? 0 : 1;
    }
    int failed = 0;
    for (Map.Entry<String, Set<DatasetName>> right : rights.entrySet()) {
      failed += isApplied(right.getKey(), right.getValue()) ? 0 : 1;
    }
    ports.metrics().shares(active, revoked, failed);
    ports.accesses().forget(now.atZone(ZoneOffset.UTC).minus(REMEMBERED).toInstant());
  }

  /** A recipient without rights needs no client. */
  private boolean isApplied(String recipient, Set<DatasetName> datasets) {
    try {
      return ports.recipients().allow(recipient, datasets) || datasets.isEmpty();
    } catch (RecipientsUnavailableException e) {
      LOG.atWarn()
          .addKeyValue("client.name", recipient)
          .setCause(e)
          .log("The rights of a recipient cannot be changed");
      return false;
    }
  }
}
