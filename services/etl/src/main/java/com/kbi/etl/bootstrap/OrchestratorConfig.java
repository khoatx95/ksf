package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.in.scheduling.OrchestratorScheduler;
import com.kbi.etl.adapter.in.scheduling.WorkerPool;
import com.kbi.etl.adapter.in.web.controller.JobController;
import com.kbi.etl.adapter.in.web.controller.RunController;
import com.kbi.etl.application.port.in.PlanRunsUseCase;
import com.kbi.etl.application.port.in.WorkRunsUseCase;
import com.kbi.etl.application.service.JobRunner;
import com.kbi.etl.application.service.JobService;
import com.kbi.etl.application.service.ProbeRunner;
import com.kbi.etl.application.service.RunPlanner;
import com.kbi.etl.application.service.RunService;
import com.kbi.etl.application.service.RunWorker;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.application.service.ports.WorkerSettings;
import com.kbi.etl.bootstrap.properties.OrchestratorProperties;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The orchestrator of PRD-016: its API, the planner and the workers. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.orchestrator")
@EnableScheduling
class OrchestratorConfig {

  @Bean
  ProbeRunner probeRunner() {
    return new ProbeRunner();
  }

  @Bean
  JobController jobController(RunPorts ports, AuditPorts audit) {
    JobService service = new JobService(ports, audit);
    return new JobController(service, service, service);
  }

  @Bean
  RunController runController(RunPorts ports, AuditPorts audit) {
    RunService service = new RunService(ports, audit);
    return new RunController(service, service, service);
  }

  @Bean
  RunPlanner runPlanner(RunPorts ports, Clock clock) {
    return new RunPlanner(ports, clock, OrchestratorProperties.MAX_ATTEMPTS);
  }

  @Bean
  RunWorker runWorker(
      RunPorts ports, List<JobRunner> runners, Clock clock, OrchestratorProperties properties) {
    return new RunWorker(
        ports,
        runners,
        clock,
        new WorkerSettings(
            "worker:" + UUID.randomUUID(),
            properties.lease(),
            properties.maxStepDuration(),
            OrchestratorProperties.MAX_ATTEMPTS,
            properties.retryDelay()));
  }

  @Bean
  OrchestratorScheduler orchestratorScheduler(PlanRunsUseCase planRuns, WorkRunsUseCase workRuns) {
    return new OrchestratorScheduler(planRuns, workRuns);
  }

  @Bean
  WorkerPool workerPool(WorkRunsUseCase workRuns, OrchestratorProperties properties) {
    return new WorkerPool(workRuns, properties.workers(), properties.pollInterval());
  }
}
