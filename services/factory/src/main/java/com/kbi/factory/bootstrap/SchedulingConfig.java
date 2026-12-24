package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.in.scheduling.ArtifactPurgeScheduler;
import com.kbi.factory.adapter.in.scheduling.ClaimExpiryScheduler;
import com.kbi.factory.adapter.in.scheduling.CodeUploadPurgeScheduler;
import com.kbi.factory.adapter.in.scheduling.JobScheduler;
import com.kbi.factory.application.port.in.DiscardCodeUploadsUseCase;
import com.kbi.factory.application.port.in.ExpireClaimsUseCase;
import com.kbi.factory.application.port.in.PurgeExpiredArtifactsUseCase;
import com.kbi.factory.application.port.in.RenewJobLeasesUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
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

  /** Also with the flag off: uploads begun before it was turned off are still discarded. */
  @Bean
  CodeUploadPurgeScheduler codeUploadPurgeScheduler(DiscardCodeUploadsUseCase uploads) {
    return new CodeUploadPurgeScheduler(uploads);
  }

  /**
   * Off with the flag: queued jobs stay queued until the feature is on again. {@code
   * factory.runs.worker=false} leaves the jobs to other instances.
   */
  @Bean
  @ConditionalOnBooleanProperty(name = {"factory.features.runs", "factory.runs.worker"})
  JobScheduler jobScheduler(RunDueJobsUseCase runJobs, RenewJobLeasesUseCase renewLeases) {
    return new JobScheduler(runJobs, renewLeases);
  }

  /** Claims are granted to agents only, so expiry runs with the MCP server. */
  @Bean
  @ConditionalOnBooleanProperty(name = {"factory.features.mcp", "factory.runs.worker"})
  ClaimExpiryScheduler claimExpiryScheduler(ExpireClaimsUseCase expireClaims) {
    return new ClaimExpiryScheduler(expireClaims);
  }
}
