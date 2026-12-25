package com.kbi.sandbox.bootstrap;

import com.kbi.sandbox.adapter.out.client.AccessTokens;
import com.kbi.sandbox.adapter.out.client.FactoryWorkQueue;
import com.kbi.sandbox.adapter.out.client.MirrorHealth;
import com.kbi.sandbox.adapter.out.client.ReposiliteMirror;
import com.kbi.sandbox.application.port.out.LibraryMirror;
import com.kbi.sandbox.application.port.out.WorkQueue;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The runner's calls to the factory and to the library mirror. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  RestClient restClient(
      RestClient.Builder builder, ObservationRegistry observations, RunnerProperties properties) {
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                // Cleartext inside the deployment's network: an upgrade to HTTP/2 gains nothing.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.http().connectTimeout())
                .build());
    requests.setReadTimeout(properties.http().readTimeout());
    return builder.requestFactory(requests).observationRegistry(observations).build();
  }

  @Bean
  WorkQueue workQueue(RestClient http, RunnerProperties properties, Clock clock) {
    RunnerProperties.Identity identity = properties.identity();
    AccessTokens tokens =
        new AccessTokens(
            http,
            new AccessTokens.Account(
                identity.tokenUri().toString(), identity.clientId(), identity.clientSecret()),
            clock);
    return new FactoryWorkQueue(http, properties.factoryUrl().toString(), tokens);
  }

  @Bean
  LibraryMirror libraryMirror(RestClient http, RunnerProperties properties) {
    return new ReposiliteMirror(http, properties.mirror().url().toString());
  }

  @Bean
  MirrorHealth mirrorHealthIndicator(LibraryMirror mirror) {
    return new MirrorHealth(mirror);
  }
}
