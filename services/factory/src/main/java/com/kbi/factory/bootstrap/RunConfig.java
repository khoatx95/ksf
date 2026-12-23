package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.pipeline.StubStepExecutor;
import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.ClaimService;
import com.kbi.factory.application.service.ClaimUpkeepService;
import com.kbi.factory.application.service.JobService;
import com.kbi.factory.application.service.RunService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.JobSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.RunProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of runs, their claims and their jobs. */
@Configuration(proxyBeanMethods = false)
class RunConfig {

  @Bean
  RunPorts runPorts(
      RunStore runs, ClaimStore claims, JobStore jobs, InputStore inputs, RunMetrics metrics) {
    return new RunPorts(runs, claims, jobs, inputs, metrics);
  }

  @Bean
  RunService runService(RunPorts ports, AccessPorts access, AuditPorts audit, RunProperties runs) {
    return new RunService(ports, access, audit, runs.maxActive());
  }

  @Bean
  ClaimService claimService(
      RunPorts ports,
      AccessPorts access,
      AuditPorts audit,
      RunProperties runs,
      SubmissionReader submissions,
      FeatureProperties features) {
    return new ClaimService(
        ports, access, audit, runs.claimTtl(), submissions, features.designStages());
  }

  @Bean
  ClaimUpkeepService claimUpkeepService(
      RunPorts ports, AccessPorts access, AuditPorts audit, RunProperties runs) {
    return new ClaimUpkeepService(ports, access, audit, runs.claimTtl());
  }

  @Bean
  JobService jobService(
      RunPorts ports, StepExecutor executor, AuditPorts audit, RunProperties runs) {
    return new JobService(
        ports,
        executor,
        audit,
        new JobSettings(
            runs.maxAttempts(), runs.lease(), runs.maxStepDuration(), runs.retryDelay()));
  }

  @Bean
  StubStepExecutor stepExecutor() {
    return new StubStepExecutor();
  }
}
