package com.kbi.etl.application.port.out;

/** Looks up where a host name leads. */
public interface HostInspector {

  /** Whether every address of the host is public; false when it has none. */
  boolean isPublic(String host);
}
