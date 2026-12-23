package com.kbi.factory.support;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** What a person's agent does with a run, through the use cases. */
public record Agent(GetTaskUseCase tasks, SubmitRunWorkUseCase submissions) {

  /** The agent of a person in a project, in one sign-in session. */
  public static AgentCaller of(Caller caller, ProjectId projectId) {
    return new AgentCaller(caller, projectId, "session-" + caller.subject());
  }

  /** Takes the run. */
  public AgentTask claim(Caller caller, ProjectId projectId, RunId runId) {
    return tasks.getTask(of(caller, projectId), new TaskQuery(runId, null)).orElseThrow();
  }

  /** Takes the run and hands the work to the factory. */
  public Run work(Caller caller, ProjectId projectId, RunId runId) {
    AgentTask task = claim(caller, projectId, runId);
    return submissions.submitWork(of(caller, projectId), runId, task.claim().claimId());
  }
}
