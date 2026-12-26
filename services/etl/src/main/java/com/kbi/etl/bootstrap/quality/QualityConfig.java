package com.kbi.etl.bootstrap.quality;

import com.kbi.etl.adapter.in.scheduling.QualityWatcher;
import com.kbi.etl.adapter.in.web.controller.QualityController;
import com.kbi.etl.adapter.out.messaging.AdminClientAccess;
import com.kbi.etl.adapter.out.messaging.KafkaBacklog;
import com.kbi.etl.adapter.out.metrics.MicrometerQualityMetrics;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.application.service.ports.WatchPorts;
import com.kbi.etl.application.service.quality.QualityService;
import com.kbi.etl.application.service.quality.QualityWatch;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The quality of the data (PRD-023). The rules are checked and shown wherever the lakehouse is;
 * what a broken rule stops is the matter of {@code etl.features.data-quality}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.lakehouse")
@EnableConfigurationProperties(QualityProperties.class)
@EnableScheduling
class QualityConfig {

  @Bean
  AdminClientAccess adminClientAccess(ConsumerFactory<?, ?> kafka) {
    return new AdminClientAccess(kafka.getConfigurationProperties());
  }

  @Bean
  QualityWatcher qualityWatcher(
      LakehousePorts lakehouse,
      RunPorts runs,
      SourceStore sources,
      TopicContract contract,
      AdminClientAccess kafka,
      MeterRegistry registry,
      Clock clock) {
    return new QualityWatcher(
        new QualityWatch(
            new WatchPorts(
                lakehouse.design(),
                lakehouse.quality(),
                runs.jobs(),
                runs.runs(),
                sources,
                lakehouse.lake(),
                contract,
                new KafkaBacklog(kafka),
                new MicrometerQualityMetrics(registry)),
            clock));
  }

  @Bean
  QualityController qualityController(LakehousePorts lakehouse, Clock clock) {
    return new QualityController(new QualityService(lakehouse.quality(), clock));
  }
}
