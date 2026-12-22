package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.pipeline.StubStepExecutor;
import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.port.out.StorageMetrics;
import com.kbi.factory.application.port.out.TraceContext;
import com.kbi.factory.application.service.ArtifactService;
import com.kbi.factory.application.service.InputService;
import com.kbi.factory.application.service.JobService;
import com.kbi.factory.application.service.ProjectService;
import com.kbi.factory.application.service.RunService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.ArtifactPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.InputPorts;
import com.kbi.factory.application.service.ports.JobSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.bootstrap.properties.RunProperties;
import com.kbi.factory.bootstrap.properties.StorageProperties;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ApplicationConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  AccessPorts accessPorts(ProjectStore projects, ProjectMetrics metrics) {
    return new AccessPorts(projects, metrics);
  }

  @Bean
  AuditPorts auditPorts(AuditJournal journal, TraceContext traces, Clock clock) {
    return new AuditPorts(journal, traces, clock);
  }

  @Bean
  RunPorts runPorts(RunStore runs, JobStore jobs, InputStore inputs, RunMetrics metrics) {
    return new RunPorts(runs, jobs, inputs, metrics);
  }

  @Bean
  RunService runService(RunPorts ports, AccessPorts access, AuditPorts audit, RunProperties runs) {
    return new RunService(ports, access, audit, runs.maxActive());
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

  @Bean
  ProjectService projectService(AccessPorts access, AuditPorts audit) {
    return new ProjectService(access, audit);
  }

  @Bean
  InputService inputService(
      InputStore inputs,
      ContentDigester digester,
      StorageMetrics metrics,
      AccessPorts access,
      AuditPorts audit,
      StorageProperties storage) {
    return new InputService(
        new InputPorts(inputs, digester, metrics), access, audit, storage.maxInputBytes());
  }

  @Bean
  ArtifactService artifactService(
      ArtifactStore artifacts,
      ContentStore contents,
      ContentDigester digester,
      StorageMetrics metrics,
      AccessPorts access,
      AuditPorts audit,
      StorageProperties storage) {
    return new ArtifactService(
        new ArtifactPorts(artifacts, contents, digester, metrics),
        access,
        audit,
        storage.maxArtifactBytes());
  }
}
