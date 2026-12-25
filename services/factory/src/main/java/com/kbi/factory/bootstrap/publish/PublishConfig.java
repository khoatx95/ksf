package com.kbi.factory.bootstrap.publish;

import com.kbi.factory.adapter.in.web.controller.PublicationController;
import com.kbi.factory.adapter.out.client.GitHubApi;
import com.kbi.factory.adapter.out.client.GitHubAppKey;
import com.kbi.factory.adapter.out.client.GitHubHost;
import com.kbi.factory.adapter.out.client.GitHubPullRequests;
import com.kbi.factory.adapter.out.metrics.MicrometerPublishMetrics;
import com.kbi.factory.adapter.out.persistence.adapter.PublicationStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.RunPublicationRepository;
import com.kbi.factory.adapter.out.pipeline.StubStepExecutor;
import com.kbi.factory.application.port.in.ReadPublicationUseCase;
import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.application.port.out.PublishMetrics;
import com.kbi.factory.application.port.out.PullRequestHost;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.DeliveryWork;
import com.kbi.factory.application.service.PublicationService;
import com.kbi.factory.application.service.PublishStep;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.PublishPorts;
import com.kbi.factory.application.service.ports.PublishSettings;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.domain.model.FactoryStep;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/**
 * Publishing what was approved as a pull request (PRD-012). Nothing of it exists without the flag,
 * which needs the code approval of PRD-011.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.publish")
@EnableConfigurationProperties(PublishProperties.class)
class PublishConfig {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
  private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

  PublishConfig(FeatureProperties features) {
    if (!features.codeApproval()) {
      throw new IllegalStateException(
          "factory.features.publish needs factory.features.code-approval");
    }
  }

  @Bean
  PublicationStoreAdapter publicationStore(
      RunPublicationRepository publications, PlatformTransactionManager transactionManager) {
    return new PublicationStoreAdapter(publications, new TransactionTemplate(transactionManager));
  }

  @Bean
  GitHubApi gitHubApi(
      PublishProperties properties,
      FeatureProperties features,
      ObservationRegistry observations,
      Clock clock) {
    String appId = properties.appId();
    String privateKey = properties.privateKey();
    if (appId == null || privateKey == null) {
      throw new IllegalStateException(
          "factory.features.publish needs factory.publish.app-id and private-key");
    }
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
    requests.setReadTimeout(READ_TIMEOUT);
    // Failed steps are retried by their job, so the client only stops calling a host that fails.
    CircuitBreaker breaker =
        CircuitBreaker.of(
            "git-host",
            CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(1)
                .build());
    return new GitHubApi(
        RestClient.builder()
            .baseUrl(properties.apiUrl().toString())
            .requestFactory(requests)
            .observationRegistry(observations)
            .defaultHeader("Accept", "application/vnd.github+json")
            .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
            .defaultHeader("User-Agent", "kbi-software-factory")
            .build(),
        breaker,
        GitHubAppKey.of(appId, privateKey),
        clock,
        features.webhooks() ? GitHubApi.FOLLOWING : GitHubApi.PUBLISHING);
  }

  @Bean
  GitHost gitHost(GitHubApi github) {
    return new GitHubHost(github);
  }

  @Bean
  PullRequestHost pullRequestHost(GitHubApi github) {
    return new GitHubPullRequests(github);
  }

  @Bean
  PublishMetrics publishMetrics(MeterRegistry registry) {
    return new MicrometerPublishMetrics(registry);
  }

  @Bean
  PublishPorts publishPorts(
      GitHost git,
      PullRequestHost pulls,
      PublicationStore publications,
      SubmissionReader submissions,
      CodeDecisionStore decisions,
      ContentDigester digester,
      PublishMetrics metrics,
      ProjectStore projects,
      MainStore mainStore) {
    return new PublishPorts(
        git, pulls, publications, submissions, decisions, digester, metrics, projects, mainStore);
  }

  @Bean
  DeliveryWork publishStep(
      PublishPorts ports,
      BuildPorts builds,
      PublishProperties properties,
      FeatureProperties features,
      Clock clock) {
    PublishSettings settings = new PublishSettings(properties.mapping(), features.webhooks());
    return new PublishStep(ports, builds, settings, clock);
  }

  /** The delivery step publishes; every other step the stub ran stays as it was. */
  @Bean
  @Primary
  StepExecutor publishingSteps(StubStepExecutor stub, DeliveryWork delivery) {
    return (run, step) ->
        step == FactoryStep.DELIVER ? delivery.deliver(run) : stub.execute(run, step);
  }

  @Bean
  ReadPublicationUseCase readPublication(PublicationStore publications, AccessPorts access) {
    return new PublicationService(publications, access);
  }

  @Bean
  PublicationController publicationController(ReadPublicationUseCase publications) {
    return new PublicationController(publications);
  }
}
