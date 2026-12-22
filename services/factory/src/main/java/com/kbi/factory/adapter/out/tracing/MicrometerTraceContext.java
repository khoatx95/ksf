package com.kbi.factory.adapter.out.tracing;

import com.kbi.factory.application.port.out.TraceContext;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;

/** The current trace ID, from Micrometer tracing. */
public final class MicrometerTraceContext implements TraceContext {

  private final Tracer tracer;

  /** Reads from the given tracer. */
  public MicrometerTraceContext(Tracer tracer) {
    this.tracer = tracer;
  }

  @Override
  public String currentTraceId() {
    Span span = tracer.currentSpan();
    return span == null ? "" : span.context().traceId();
  }
}
