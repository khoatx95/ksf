package com.kbi.sandbox.bootstrap;

import com.kbi.sandbox.adapter.in.scheduling.LeftoverCleanup;
import com.kbi.sandbox.adapter.in.scheduling.WorkPoller;
import com.kbi.sandbox.adapter.out.metrics.MicrometerBuildMetrics;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.application.service.BuildService;
import com.kbi.sandbox.application.service.WorkService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The runner's builds and the work that starts them. */
@Configuration(proxyBeanMethods = false)
class RunnerConfig {

  @Bean
  BuildService buildService(
      Sandbox sandbox,
      LibraryMirror mirror,
      MeterRegistry registry,
      Clock clock,
      RunnerProperties properties) {
    return new BuildService(
        sandbox,
        mirror,
        new MicrometerBuildMetrics(registry),
        clock,
        new BuildService.Limits(properties.limits().time(), properties.limits().reviewTime()));
  }

  @Bean(destroyMethod = "shutdownNow")
  ExecutorService buildExecutor(RunnerProperties properties) {
    return Executors.newFixedThreadPool(properties.concurrency());
  }

  @Bean
  WorkService workService(
      WorkQueue queue,
      Sandbox sandbox,
      BuildService builds,
      ExecutorService executor,
      RunnerProperties properties) {
    return new WorkService(queue, sandbox, builds, executor, properties.concurrency());
  }

  @Bean
  WorkPoller workPoller(WorkService work) {
    return new WorkPoller(work);
  }

  @Bean
  LeftoverCleanup leftoverCleanup(WorkService work) {
    return new LeftoverCleanup(work);
  }
}
