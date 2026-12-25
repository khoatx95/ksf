package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.pipeline.StubStepExecutor;
import com.kbi.factory.adapter.out.scaffold.ClasspathStarterLibrary;
import com.kbi.factory.adapter.out.scaffold.ContractOperationTests;
import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.RunMetrics;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.ScaffoldMetrics;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.ClaimService;
import com.kbi.factory.application.service.ClaimUpkeepService;
import com.kbi.factory.application.service.CodeBuilding;
import com.kbi.factory.application.service.JobService;
import com.kbi.factory.application.service.ProductMain;
import com.kbi.factory.application.service.RunService;
import com.kbi.factory.application.service.ScaffoldStep;
import com.kbi.factory.application.service.ScaffoldWork;
import com.kbi.factory.application.service.TaskFiles;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.JobSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.application.service.ports.ScaffoldPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.RunProperties;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of runs, their claims and their jobs. */
@Configuration(proxyBeanMethods = false)
class RunConfig {

  RunConfig(FeatureProperties features) {
    // Only an approval in the console leads to a scaffold.
    if (features.scaffolding() && !features.console()) {
      throw new IllegalStateException(
          "factory.features.scaffolding needs factory.features.console");
    }
  }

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
      TaskFiles files,
      ObjectProvider<ProductMain> product) {
    return new ClaimService(
        ports,
        access,
        audit,
        runs.claimTtl(),
        files,
        product.getIfAvailable(() -> ProductMain.NONE));
  }

  @Bean
  TaskFiles taskFiles(
      SubmissionReader submissions,
      ScaffoldStore scaffolds,
      CodeStore code,
      MainStore mainStore,
      FeatureProperties features) {
    return new TaskFiles(
        submissions,
        scaffolds,
        features.designStages(),
        features.codeSubmission() ? code : null,
        mainStore);
  }

  @Bean
  ClaimUpkeepService claimUpkeepService(
      RunPorts ports, AccessPorts access, AuditPorts audit, RunProperties runs) {
    return new ClaimUpkeepService(ports, access, audit, runs.claimTtl());
  }

  @Bean
  JobService jobService(
      RunPorts ports,
      StepExecutor executor,
      ScaffoldWork scaffolding,
      CodeBuilding building,
      AuditPorts audit,
      RunProperties runs) {
    return new JobService(
        ports,
        executor,
        scaffolding,
        building,
        audit,
        new JobSettings(
            runs.maxAttempts(), runs.lease(), runs.maxStepDuration(), runs.retryDelay()));
  }

  @Bean
  StubStepExecutor stepExecutor() {
    return new StubStepExecutor();
  }

  @Bean
  ScaffoldStep scaffoldStep(
      ScaffoldPorts scaffolds, ObjectProvider<ProductMain> product, Clock clock) {
    // Present with the flag off too: a job queued before it was turned off still runs.
    return new ScaffoldStep(scaffolds, product.getIfAvailable(() -> ProductMain.NONE), clock);
  }

  @Bean
  ScaffoldPorts scaffoldPorts(
      SubmissionReader submissions, ScaffoldStore scaffolds, ScaffoldMetrics metrics) {
    return new ScaffoldPorts(
        new ClasspathStarterLibrary(),
        new ContractOperationTests(),
        submissions,
        scaffolds,
        metrics);
  }
}
