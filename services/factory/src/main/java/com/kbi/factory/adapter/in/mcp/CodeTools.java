package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.port.in.RenewClaimsUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.RunId;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** The tool of PRD-008: an agent submits the code and tests of its run. */
public final class CodeTools {

  private static final String DESCRIPTION =
      "Stores your changes to the project of a run you hold as a new code version. Send whole files"
          + " in files, paths to remove in deletions, and in libraries every library the project"
          + " needs beyond the starter's (leave it out to keep them). baseVersion is the code"
          + " version your changes are against: the one get_task names, 0 before the first. A"
          + " locked path or a path outside the project refuses the whole submission. Over 1 MiB,"
          + " send part instead: the JSON object {files, deletions, libraries} cut into strings of"
          + " at most 1 MiB, all with the same requestId, total and SHA-256 digest of the whole"
          + " text; at most 32 MiB.";

  private final SubmitCodeUseCase submitCode;
  private final RenewClaimsUseCase renewClaims;
  private final ToolDefinitions definitions;
  private final JsonMapper mapper;

  private final boolean builds;

  /** Answers the tool with the use cases; {@code builds} when the factory builds each version. */
  public CodeTools(
      SubmitCodeUseCase submitCode,
      RenewClaimsUseCase renewClaims,
      McpCallContext calls,
      JsonMapper mapper,
      boolean builds) {
    this.builds = builds;
    this.submitCode = submitCode;
    this.renewClaims = renewClaims;
    this.definitions = new ToolDefinitions(calls);
    this.mapper = mapper;
  }

  /** The tools the server offers for the code stage. */
  public List<McpSyncTool> tools() {
    return List.of(submitCode());
  }

  private McpSyncTool submitCode() {
    return definitions.tool(
        "submit_code",
        DESCRIPTION,
        ToolDefinitions.schema(
            properties(), List.of("runId", "claimId", "requestId", "baseVersion")),
        false,
        (agent, arguments) -> {
          ClaimId claimId = new ClaimId(arguments.id("claimId"));
          renewClaims.renew(agent, claimId);
          CodeArguments code = new CodeArguments(arguments);
          CodeRequestCommand request =
              new CodeRequestCommand(
                  new RunId(arguments.id("runId")),
                  claimId,
                  arguments.id("requestId"),
                  code.baseVersion());
          return List.of(
              answer(
                  code.isPart()
                      ? submitCode.submitCodePart(agent, request, code.part())
                      : submitCode.submitCode(agent, request, code.change())));
        });
  }

  private static Map<String, Object> properties() {
    Map<String, Object> texts = Map.of("type", "array", "items", Map.of("type", "string"));
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("runId", ToolDefinitions.string("ID of the run"));
    properties.put("claimId", ToolDefinitions.string("claimId that get_task returned"));
    properties.put(
        "requestId",
        ToolDefinitions.string(
            "A new UUID for each submission; send the same one for all its parts, or to repeat a"
                + " request whose answer you did not get"));
    properties.put("baseVersion", Map.of("type", "integer", "minimum", 0));
    properties.put(
        "files",
        Map.of(
            "type",
            "array",
            "maxItems",
            CodeArguments.MAX_ENTRIES,
            "items",
            ToolDefinitions.schema(
                Map.of(
                    "path",
                    ToolDefinitions.string("Path from the root of the project"),
                    "content",
                    ToolDefinitions.string("The whole text of the file")),
                List.of("path", "content"))));
    properties.put("deletions", texts);
    properties.put("libraries", texts);
    properties.put(
        "part",
        ToolDefinitions.schema(
            Map.of(
                "number",
                Map.of("type", "integer", "minimum", 1),
                "total",
                Map.of("type", "integer", "minimum", 1),
                "digest",
                ToolDefinitions.string("SHA-256 of the whole document, 64 hexadecimal digits"),
                "data",
                ToolDefinitions.string("This part of the document")),
            List.of("number", "total", "digest", "data")));
    return properties;
  }

  private String answer(CodeOutcome outcome) {
    Map<String, Object> answer = new LinkedHashMap<>();
    switch (outcome) {
      case CodeOutcome.Stored stored -> {
        answer.put("codeVersion", stored.codeVersion());
        answer.put("rules", stored.rules());
        answer.put(
            "next",
            builds
                ? "The factory builds it now. get_report tells the result; after a failed build,"
                    + " take the run again with get_task."
                : "Submit further changes against this codeVersion.");
      }
      case CodeOutcome.Incomplete incomplete -> {
        answer.put("missingParts", incomplete.missingParts());
        answer.put("next", "Send the missing parts; an upload is discarded after 60 minutes.");
      }
      case CodeOutcome.Refused refused ->
          throw new RejectedSubmissionException(
              mapper.writeValueAsString(Map.of("errors", refused.errors())));
    }
    return mapper.writeValueAsString(answer);
  }
}
