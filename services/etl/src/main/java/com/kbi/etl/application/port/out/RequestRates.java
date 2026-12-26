package com.kbi.etl.application.port.out;

import java.time.Duration;

/** Counts the requests of each client. */
public interface RequestRates {

  /** Counts a request; returns how long the client has to wait, zero when it may go on. */
  Duration take(String client, int requestsPerMinute);
}
