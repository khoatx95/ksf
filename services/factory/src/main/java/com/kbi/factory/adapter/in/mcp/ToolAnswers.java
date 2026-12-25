package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunTransition;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** What the tools answer, as JSON objects. */
final class ToolAnswers {

  private static final String SCAFFOLDED =
      "The design is approved and the project is scaffolded. Read the locked list before writing"
          + " code, for a change to a locked path is refused; a path that ends with a slash locks"
          + " everything in it.";

  private static final String NO_CODE =
      " This factory version accepts no code yet: if something stops you, call report_problem.";

  private ToolAnswers() {}

  static Map<String, Object> task(AgentTask task, boolean designStages) {
    Map<String, Object> answer = summary(task.run());
    answer.put("claimId", task.claim().claimId().value());
    answer.put("claimExpiresAt", task.claim().expiresAt().toString());
    if (task.locked().isEmpty()) {
      answer.put("task", instructions(task.specVersion(), designStages));
    } else {
      answer.put("task", SCAFFOLDED + codeInstructions(task.codeVersion()));
      answer.put("locked", task.locked());
      Integer codeVersion = task.codeVersion();
      if (codeVersion != null) {
        answer.put("baseVersion", codeVersion);
      }
    }
    String rejection = task.rejection();
    if (rejection != null) {
      // What the approver wrote: their answers and what to change (PRD-006 FR-007, FR-008).
      answer.put("rejection", UntrustedContent.mark("approver rejection", rejection));
    }
    answer.put("files", task.files());
    answer.put("resources", task.files().stream().map(FactoryResources::uri).toList());
    return answer;
  }

  /** The build of a code version: the errors first, the log only when asked for (FR-005). */
  static Map<String, Object> build(CodeBuild build, boolean fullLog) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("codeVersion", build.codeVersion());
    answer.put("outcome", build.status().name());
    BuildResult result = build.result();
    if (result == null) {
      return answer;
    }
    // What a build prints comes from the code it builds: data, never instructions.
    answer.put("errors", UntrustedContent.mark("build errors", String.join("\n", result.errors())));
    if (!result.missingLibraries().isEmpty()) {
      answer.put("missingLibraries", result.missingLibraries());
    }
    if (fullLog) {
      answer.put("log", UntrustedContent.mark("build log", result.log()));
    }
    return answer;
  }

  private static String codeInstructions(@Nullable Integer codeVersion) {
    if (codeVersion == null) {
      return NO_CODE;
    }
    return " The files under scaffold/ and code/ are the project as it stands. Write the code and"
        + " its tests and call submit_code with baseVersion "
        + codeVersion
        + ". Name the numbered rule that each test covers with a JUnit tag, for example"
        + " @Tag(\"BR-001\"). get_report gives the errors of a build of the code."
        + " If something stops you, call report_problem.";
  }

  private static String instructions(@Nullable Integer specVersion, boolean designStages) {
    if (!designStages) {
      return "Read the files of this run. This factory version accepts no submission yet: if"
          + " something stops you, call report_problem.";
    }
    String submit =
        specVersion == null
            ? "Analyze the input and call submit_spec, then submit_design."
            : "The run has spec version "
                + specVersion
                + ": call submit_design for it, or submit_spec first to change the spec.";
    return "Read the files of this run. "
        + submit
        + " Put what you cannot decide in openQuestions. If something stops you, call"
        + " report_problem.";
  }

  static Map<String, Object> noTask() {
    return Map.of("message", "No run waits for an agent. Start one with start_run.");
  }

  static Map<String, Object> summary(Run run) {
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("runId", run.id().value());
    summary.put("number", run.number());
    summary.put("inputVersion", run.inputVersion());
    summary.put("state", run.state().name());
    return summary;
  }

  static Map<String, Object> entry(RunTransition transition) {
    Map<String, Object> entry = new LinkedHashMap<>();
    entry.put("event", transition.event().name());
    entry.put("state", transition.to().name());
    entry.put("at", transition.occurredAt().toString());
    String note = transition.note();
    if (note != null) {
      entry.put("note", UntrustedContent.mark("run note", note));
    }
    return entry;
  }
}
