package com.kbi.etl.domain.model;

import java.util.List;
import java.util.Locale;

/**
 * The hosts that the operator lets sources use (PRD-015 FR-005). An exact entry is trusted wherever
 * it leads; a wildcard entry such as {@code *.example.com} only while its host has public
 * addresses.
 */
public record AllowedHosts(List<String> entries) {

  /** Copies the list. */
  public AllowedHosts {
    entries = entries.stream().map(entry -> entry.toLowerCase(Locale.ROOT)).toList();
  }

  /** Whether the host is named itself. */
  public boolean names(String host) {
    return entries.contains(host.toLowerCase(Locale.ROOT));
  }

  /** Whether a wildcard covers the host. */
  public boolean covers(String host) {
    String name = host.toLowerCase(Locale.ROOT);
    return entries.stream()
        .filter(entry -> entry.startsWith("*."))
        .anyMatch(entry -> name.endsWith(entry.substring(1)) && name.length() >= entry.length());
  }
}
