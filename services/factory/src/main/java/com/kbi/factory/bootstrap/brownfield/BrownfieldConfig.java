package com.kbi.factory.bootstrap.brownfield;

import com.kbi.factory.adapter.out.metrics.MicrometerReturnMetrics;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.ReturnMetrics;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.service.MainReturns;
import com.kbi.factory.application.service.ProductMain;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.ProductPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.publish.PublishProperties;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.RepositoryName;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Keeps runs on the latest {@code main} of their project's repository (PRD-014), which publishing
 * names and reaches.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.brownfield")
class BrownfieldConfig {

  BrownfieldConfig(FeatureProperties features) {
    if (!features.publish()) {
      throw new IllegalStateException("factory.features.brownfield needs factory.features.publish");
    }
  }

  @Bean
  ReturnMetrics returnMetrics(MeterRegistry registry) {
    return new MicrometerReturnMetrics(registry);
  }

  @Bean
  ProductPorts productPorts(
      GitHost git,
      ProjectStore projects,
      MainStore main,
      CodeStore code,
      ScaffoldStore scaffolds,
      ContentDigester digester,
      ReturnMetrics metrics) {
    return new ProductPorts(git, projects, main, code, scaffolds, digester, metrics);
  }

  @Bean
  ProductMain productMain(ProductPorts ports, PublishProperties properties, AuditPorts audit) {
    Map<ProjectName, RepositoryName> repositories = properties.mapping();
    return new MainReturns(ports, name -> Optional.ofNullable(repositories.get(name)), audit);
  }
}
