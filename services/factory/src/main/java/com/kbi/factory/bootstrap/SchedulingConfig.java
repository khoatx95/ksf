package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.scheduling.ArtifactPurgeScheduler;
import com.kbi.factory.application.port.in.PurgeExpiredArtifactsUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The scheduled triggers. The purge runs whatever the flags say: retention applies to what is
 * stored.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {

  @Bean
  ArtifactPurgeScheduler artifactPurgeScheduler(PurgeExpiredArtifactsUseCase purge) {
    return new ArtifactPurgeScheduler(purge);
  }
}
