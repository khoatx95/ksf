package com.kbi.factory.adapter.in.web.error;

import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** The RFC 9457 problem details of this API: a stable code and the request's trace ID. */
public final class Problems {

  private Problems() {}

  /** A problem with the stable error code clients match on. */
  public static ProblemDetail of(HttpStatusCode status, String code, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    decorate(problem, code);
    return problem;
  }

  static void decorate(ProblemDetail problem, String code) {
    problem.setProperty("code", code);
    String traceId = MDC.get("traceId");
    if (traceId != null) {
      problem.setProperty("traceId", traceId);
    }
  }
}
