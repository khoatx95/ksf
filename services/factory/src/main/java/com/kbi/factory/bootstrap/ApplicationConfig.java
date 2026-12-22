package com.kbi.factory.bootstrap;

import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.TraceContext;
import com.kbi.factory.application.service.ProjectService;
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
  ProjectService projectService(
      ProjectStore store,
      AuditJournal journal,
      TraceContext traces,
      ProjectMetrics metrics,
      Clock clock) {
    return new ProjectService(store, journal, traces, metrics, clock);
  }
}
