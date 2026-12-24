package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunTransition;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** What the tools answer, as JSON objects. */
final class ToolAnswers {

  private ToolAnswers() {}

  static Map<String, Object> task(AgentTask task, boolean designStages) {
    Map<String, Object> answer = summary(task.run());
    answer.put("claimId", task.claim().claimId().value());
    answer.put("claimExpiresAt", task.claim().expiresAt().toString());
    answer.put("task", instructions(task.specVersion(), designStages));
    String rejection = task.rejection();
    if (rejection != null) {
      // What the approver wrote: their answers and what to change (PRD-006 FR-007, FR-008).
      answer.put("rejection", UntrustedContent.mark("approver rejection", rejection));
    }
    answer.put("files", task.files());
    answer.put("resources", task.files().stream().map(FactoryResources::uri).toList());
    return answer;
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
