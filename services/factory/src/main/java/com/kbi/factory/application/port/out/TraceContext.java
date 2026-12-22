package com.kbi.factory.application.port.out;

/** The trace of the current request, the correlation ID of DEC-013 K6. */
public interface TraceContext {

  /** The W3C trace ID, or an empty string outside a trace. */
  String currentTraceId();
}
