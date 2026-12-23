package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.identity.AgentCaller;
import io.micrometer.core.instrument.MeterRegistry;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.server.McpTransportContextExtractor;
import java.security.Principal;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.function.ServerRequest;

/** Who makes an MCP call, taken from the authenticated request, and the count of calls. */
public final class McpCallContext {

  private static final String AGENT = "factory.agent";

  private final MeterRegistry registry;

  /** Counts calls in the registry. */
  public McpCallContext(MeterRegistry registry) {
    this.registry = registry;
  }

  /** Hands the authenticated agent of a request to the handler of its call. */
  public static McpTransportContextExtractor<ServerRequest> extractor() {
    return request -> {
      Principal principal = request.servletRequest().getUserPrincipal();
      return principal instanceof Authentication authentication
              && authentication.getPrincipal() instanceof AgentCaller agent
          ? McpTransportContext.create(Map.of(AGENT, agent))
          : McpTransportContext.EMPTY;
    };
  }

  static AgentCaller agent(McpRequestContext context) {
    if (context.transportContext().get(AGENT) instanceof AgentCaller agent) {
      return agent;
    }
    // The security chain lets no unauthenticated request reach the server.
    throw new IllegalStateException("MCP call without an agent");
  }

  void count(String operation, boolean failed) {
    registry
        .counter(
            "kbi.factory.mcp.calls",
            "operation",
            operation,
            "outcome",
            failed ? "error" : "success")
        .increment();
  }
}
