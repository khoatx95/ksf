package com.kbi.factory.adapter.in.mcp;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunTransition;
import java.util.LinkedHashMap;
import java.util.Map;

/** What the tools answer, as JSON objects. */
final class ToolAnswers {

  private ToolAnswers() {}

  static Map<String, Object> task(AgentTask task) {
    Map<String, Object> answer = summary(task.run());
    answer.put("claimId", task.claim().claimId().value());
    answer.put("claimExpiresAt", task.claim().expiresAt().toString());
    answer.put(
        "task",
        "Read the files of this run. This factory version accepts no submission yet: if something"
            + " stops you, call report_problem.");
    answer.put("files", task.files());
    answer.put("resources", task.files().stream().map(FactoryResources::uri).toList());
    return answer;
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
