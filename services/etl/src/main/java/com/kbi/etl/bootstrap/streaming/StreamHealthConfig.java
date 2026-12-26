package com.kbi.etl.bootstrap.streaming;

import com.kbi.etl.adapter.in.streaming.StreamRunner;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Whether raw events are processed, where they should be. */
@Configuration(proxyBeanMethods = false)
class StreamHealthConfig {

  @Bean
  HealthIndicator streamHealthIndicator(ObjectProvider<StreamRunner> runner) {
    return () -> {
      StreamRunner stream = runner.getIfAvailable();
      return (stream == null || stream.isRunning() ? Health.up() : Health.down()).build();
    };
  }
}
