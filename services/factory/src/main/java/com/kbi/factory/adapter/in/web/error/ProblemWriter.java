package com.kbi.factory.adapter.in.web.error;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/** Writes a problem where no handler method runs: in the security chain and in filters. */
public final class ProblemWriter {

  private final JsonMapper mapper;

  /** Writes problems where no controller runs. */
  public ProblemWriter(JsonMapper mapper) {
    this.mapper = mapper;
  }

  /** Writes the problem as the response. */
  public void write(HttpServletResponse response, HttpStatus status, String code, String detail)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.getOutputStream().write(mapper.writeValueAsBytes(Problems.of(status, code, detail)));
  }
}
