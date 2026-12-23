package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.ProjectFile;
import com.kbi.factory.domain.model.ProjectFilePath;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncResource;
import java.util.List;
import org.springframework.ai.mcp.modern.SyncResourceRegistration;
import org.springframework.ai.mcp.modern.SyncResourceTemplateRegistration;

/** The files of a project as MCP resources: the same content as read_files (PRD-004 FR-007). */
public final class FactoryResources {

  private static final String SCHEME = "factory://";

  private final FactoryUseCases useCases;
  private final McpCallContext calls;
  private final boolean designStages;

  /** Answers resource reads with the use cases; {@code designStages} as PRD-005 sets it. */
  public FactoryResources(FactoryUseCases useCases, McpCallContext calls, boolean designStages) {
    this.designStages = designStages;
    this.useCases = useCases;
    this.calls = calls;
  }

  /** The resources that exist in every project. */
  public List<SyncResourceRegistration> resources() {
    McpSchema.Resource rules =
        McpSchema.Resource.builder(uri(ProjectFilePath.CODING_RULES), "coding-rules")
            .description("The coding rules of the factory")
            .mimeType("text/markdown")
            .build();
    if (!designStages) {
      return List.of(SyncResourceRegistration.of(rules, handler()));
    }
    McpSchema.Resource specSchema =
        McpSchema.Resource.builder(uri(ProjectFilePath.SPEC_SCHEMA), "spec-schema")
            .description("The JSON Schema of the spec that submit_spec takes")
            .mimeType("application/schema+json")
            .build();
    return List.of(
        SyncResourceRegistration.of(rules, handler()),
        SyncResourceRegistration.of(specSchema, handler()));
  }

  /** The resources named by a number. */
  public List<SyncResourceTemplateRegistration> templates() {
    McpSchema.ResourceTemplate input =
        McpSchema.ResourceTemplate.builder(SCHEME + "input/{version}", "input")
            .description("One version of the project's input")
            .mimeType("text/plain")
            .build();
    if (!designStages) {
      return List.of(SyncResourceTemplateRegistration.of(input, handler()));
    }
    return List.of(
        SyncResourceTemplateRegistration.of(input, handler()),
        template("spec/{version}", "spec", "application/json"),
        template("design/{version}/openapi.yaml", "design-contract", "text/plain"),
        template("design/{version}/db/migration/{name}", "design-migration", "text/plain"));
  }

  private SyncResourceTemplateRegistration template(String path, String name, String mediaType) {
    McpSchema.ResourceTemplate template =
        McpSchema.ResourceTemplate.builder(SCHEME + path, name)
            .description("A submitted " + name.replace('-', ' '))
            .mimeType(mediaType)
            .build();
    return SyncResourceTemplateRegistration.of(template, handler());
  }

  static String uri(String path) {
    return SCHEME + path;
  }

  private McpSyncResource.Handler handler() {
    return (context, request) -> {
      AgentCaller agent = McpCallContext.agent(context);
      try {
        useCases.renewClaims().renew(agent, null);
        ProjectFile file =
            useCases
                .readFiles()
                .read(agent.caller(), agent.projectId(), request.uri().replace(SCHEME, ""));
        calls.count("resources/read", false);
        McpSchema.ResourceContents contents =
            McpSchema.TextResourceContents.builder(
                    request.uri(), UntrustedContent.mark(file.path(), file.text()))
                .mimeType(file.mediaType())
                .build();
        return McpSyncResponse.result(
            McpSchema.ReadResourceResult.builder(List.of(contents))
                .ttlMs(0)
                .cacheScope(McpSchema.CacheScope.PRIVATE)
                .build());
      } catch (RuntimeException e) {
        calls.count("resources/read", true);
        throw McpException.invalidParams(ToolFailures.describe("resources/read", e));
      }
    };
  }
}
