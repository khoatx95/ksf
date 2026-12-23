package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.command.SubmitSpecCommand;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.port.in.RenewClaimsUseCase;
import com.kbi.factory.application.port.in.SubmitDesignUseCase;
import com.kbi.factory.application.port.in.SubmitSpecUseCase;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.RunId;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** The tools of PRD-005: an agent submits the spec of its run and then the design. */
public final class SubmissionTools {

  /** The most migrations one design has. */
  private static final int MAX_MIGRATIONS = 200;

  private static final Map<String, Object> RUN_ID = ToolDefinitions.string("ID of the run");
  private static final Map<String, Object> CLAIM_ID =
      ToolDefinitions.string("claimId that get_task returned");
  private static final Map<String, Object> REQUEST_ID =
      ToolDefinitions.string(
          "A new UUID for each submission; send the same one only to repeat a request whose answer"
              + " you did not get");

  private final SubmitSpecUseCase submitSpec;
  private final SubmitDesignUseCase submitDesign;
  private final RenewClaimsUseCase renewClaims;
  private final ToolDefinitions definitions;
  private final JsonMapper mapper;

  /** Answers the submission tools with the use cases. */
  public SubmissionTools(
      SubmitSpecUseCase submitSpec,
      SubmitDesignUseCase submitDesign,
      RenewClaimsUseCase renewClaims,
      McpCallContext calls,
      JsonMapper mapper) {
    this.submitSpec = submitSpec;
    this.submitDesign = submitDesign;
    this.renewClaims = renewClaims;
    this.definitions = new ToolDefinitions(calls);
    this.mapper = mapper;
  }

  /** The tools the server offers for the design stages. */
  public List<McpSyncTool> tools() {
    return List.of(submitSpec(), submitDesign());
  }

  private McpSyncTool submitSpec() {
    return definitions.tool(
        "submit_spec",
        "Stores the requirements spec of a run you hold as a new version. The spec has entities,"
            + " rules numbered BR-001 and up, useCases, assumptions and openQuestions, each"
            + " question with an answer that stays empty until a person answers. The exact shape is"
            + " the file rules/spec-schema.json. A refusal lists every error and changes nothing.",
        ToolDefinitions.schema(
            Map.of(
                "runId",
                RUN_ID,
                "claimId",
                CLAIM_ID,
                "requestId",
                REQUEST_ID,
                "spec",
                Map.of("type", "object", "description", "The spec, as rules/spec-schema.json")),
            List.of("runId", "claimId", "requestId", "spec")),
        false,
        (agent, arguments) -> {
          ClaimId claimId = new ClaimId(arguments.id("claimId"));
          renewClaims.renew(agent, claimId);
          SubmissionOutcome outcome =
              submitSpec.submitSpec(
                  agent,
                  new SubmitSpecCommand(
                      new RunId(arguments.id("runId")),
                      claimId,
                      arguments.id("requestId"),
                      mapper.writeValueAsString(arguments.object("spec"))));
          return List.of(answer(outcome));
        });
  }

  private McpSyncTool submitDesign() {
    return definitions.tool(
        "submit_design",
        "Stores the design of the latest spec version of a run you hold, and hands the run to the"
            + " factory. Send one OpenAPI 3.0 or 3.1 contract without references outside itself,"
            + " and the database schema as PostgreSQL Flyway migrations. A refusal lists every"
            + " error and changes nothing.",
        ToolDefinitions.schema(
            Map.of(
                "runId",
                RUN_ID,
                "claimId",
                CLAIM_ID,
                "requestId",
                REQUEST_ID,
                "specVersion",
                Map.of("type", "integer", "minimum", 1),
                "openapi",
                ToolDefinitions.string("The OpenAPI contract, as YAML or JSON text"),
                "migrations",
                Map.of(
                    "type",
                    "array",
                    "minItems",
                    1,
                    "maxItems",
                    MAX_MIGRATIONS,
                    "items",
                    ToolDefinitions.schema(
                        Map.of(
                            "name",
                            ToolDefinitions.string("File name, such as V1__create_order.sql"),
                            "sql",
                            ToolDefinitions.string("Content of the file")),
                        List.of("name", "sql")))),
            List.of("runId", "claimId", "requestId", "specVersion", "openapi", "migrations")),
        false,
        (agent, arguments) -> {
          ClaimId claimId = new ClaimId(arguments.id("claimId"));
          renewClaims.renew(agent, claimId);
          List<MigrationFile> migrations =
              arguments.objects("migrations", MAX_MIGRATIONS).stream()
                  .map(file -> new MigrationFile(file.text("name"), file.text("sql")))
                  .toList();
          SubmissionOutcome outcome =
              submitDesign.submitDesign(
                  agent,
                  new SubmitDesignCommand(
                      new RunId(arguments.id("runId")),
                      claimId,
                      arguments.id("requestId"),
                      arguments.positive("specVersion"),
                      new DesignDocument(arguments.text("openapi"), migrations)));
          return List.of(answer(outcome));
        });
  }

  private String answer(SubmissionOutcome outcome) {
    Map<String, Object> answer = new LinkedHashMap<>();
    switch (outcome) {
      case SubmissionOutcome.SpecStored stored -> {
        answer.put("specVersion", stored.specVersion());
        answer.put("unansweredQuestions", stored.unansweredQuestions());
        answer.put("next", "Call submit_design with this specVersion.");
      }
      case SubmissionOutcome.DesignStored stored -> {
        answer.put("designVersion", stored.designVersion());
        answer.put("specVersion", stored.specVersion());
        answer.put("next", "The factory has the run now; get_report tells its state.");
      }
      case SubmissionOutcome.Rejected rejected ->
          throw new RejectedSubmissionException(
              mapper.writeValueAsString(Map.of("errors", rejected.errors())));
    }
    return mapper.writeValueAsString(answer);
  }
}
