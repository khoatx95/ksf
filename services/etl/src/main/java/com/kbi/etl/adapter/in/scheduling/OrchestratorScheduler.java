package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.PlanRunsUseCase;
import com.kbi.etl.application.port.in.WorkRunsUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Plans the due runs and keeps the leases of the runs under way. */
public class OrchestratorScheduler {

  private final PlanRunsUseCase planRuns;
  private final WorkRunsUseCase workRuns;

  /** Drives the orchestrator with the use cases. */
  public OrchestratorScheduler(PlanRunsUseCase planRuns, WorkRunsUseCase workRuns) {
    this.planRuns = planRuns;
    this.workRuns = workRuns;
  }

  /** Queues the due runs. */
  @Scheduled(fixedDelayString = "${etl.orchestrator.plan-interval}")
  public void plan() {
    planRuns.plan();
  }

  /** Runs on another thread than the planning, so a slow plan costs no lease. */
  @Scheduled(fixedDelayString = "${etl.orchestrator.heartbeat-interval}")
  public void renewLeases() {
    workRuns.renewLeases();
  }
}
