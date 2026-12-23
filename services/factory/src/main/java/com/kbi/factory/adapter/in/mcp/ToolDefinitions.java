package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.domain.model.ClaimId;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;

/** How a tool is declared and called: its schema, its count and the answer to a failure. */
final class ToolDefinitions {

  private final McpCallContext calls;

  ToolDefinitions(McpCallContext calls) {
    this.calls = calls;
  }

  McpSyncTool tool(
      String name,
      String description,
      Map<String, Object> inputSchema,
      boolean readOnly,
      BiFunction<AgentCaller, ToolArguments, List<String>> call) {
    McpSchema.Tool definition =
        McpSchema.Tool.builder(name, inputSchema)
            .description(description)
            .annotations(McpSchema.ToolAnnotations.builder().readOnlyHint(readOnly).build())
            .build();
    return McpSyncTool.of(
        definition,
        (context, request) -> {
          AgentCaller agent = McpCallContext.agent(context);
          try {
            List<String> answer = call.apply(agent, new ToolArguments(request.arguments()));
            calls.count(name, false);
            return McpSyncResponse.result(result(answer, false));
          } catch (RuntimeException e) {
            calls.count(name, true);
            return McpSyncResponse.result(result(List.of(ToolFailures.describe(name, e)), true));
          }
        });
  }

  private static McpSchema.CallToolResult result(List<String> texts, boolean failed) {
    McpSchema.CallToolResult.Builder result = McpSchema.CallToolResult.builder().isError(failed);
    texts.forEach(text -> result.addContent(McpSchema.TextContent.builder(text).build()));
    return result.build();
  }

  static @Nullable ClaimId claim(@Nullable UUID value) {
    return value == null ? null : new ClaimId(value);
  }

  static Map<String, Object> string(String description) {
    return Map.of("type", "string", "description", description);
  }

  static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
    return Map.of(
        "type",
        "object",
        "properties",
        properties,
        "required",
        required,
        "additionalProperties",
        false);
  }
}
