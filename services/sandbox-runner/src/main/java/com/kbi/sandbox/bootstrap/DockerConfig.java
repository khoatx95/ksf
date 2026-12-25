package com.kbi.sandbox.bootstrap;

import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import com.kbi.sandbox.adapter.out.docker.Containers;
import com.kbi.sandbox.adapter.out.docker.DockerApi;
import com.kbi.sandbox.adapter.out.docker.DockerHealth;
import com.kbi.sandbox.adapter.out.docker.DockerSandbox;
import com.kbi.sandbox.adapter.out.docker.DockerSession;
import com.kbi.sandbox.adapter.out.docker.SandboxSettings;
import com.kbi.sandbox.application.port.out.Sandbox;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The runner's use of the Docker engine, which only this service reaches. */
@Configuration(proxyBeanMethods = false)
class DockerConfig {

  /** Longer than any call of the engine takes: a pull of the build image. */
  private static final Duration ENGINE = Duration.ofMinutes(10);

  @Bean(destroyMethod = "close")
  DockerHttpClient dockerHttpClient(RunnerProperties properties) {
    return new ZerodepDockerHttpClient.Builder()
        .dockerHost(properties.docker().host())
        .connectionTimeout(properties.http().connectTimeout())
        .responseTimeout(ENGINE)
        .build();
  }

  @Bean
  DockerApi dockerApi(DockerHttpClient transport) {
    return new DockerApi(transport);
  }

  @Bean
  SandboxSettings sandboxSettings(RunnerProperties properties) {
    RunnerProperties.Docker engine = properties.docker();
    RunnerProperties.Limits limits = properties.limits();
    return new SandboxSettings(
        properties.scope(),
        new SandboxSettings.Images(
            engine.buildImage(),
            engine.databaseImage(),
            engine.gitleaksImage(),
            engine.semgrepImage()),
        new SandboxSettings.Limits(
            engine.runtime(),
            limits.memory().toBytes(),
            limits.cpus() * 1_000_000_000L,
            limits.processes(),
            limits.databaseStart()),
        properties.mirror().container(),
        properties.mirror().sandboxUrl().toString(),
        new SandboxSettings.Commands(
            engine.buildCommand(),
            engine.testCommand(),
            engine.gitleaksCommand(),
            engine.semgrepCommand(),
            engine.mutationCommand(),
            engine.artifact()));
  }

  @Bean
  Containers containers(DockerApi docker, SandboxSettings settings) {
    return new Containers(docker, settings);
  }

  @Bean
  Sandbox sandbox(DockerApi docker, SandboxSettings settings, Containers containers) {
    return new DockerSandbox(
        docker,
        settings,
        containers,
        name -> new DockerSession(docker, containers, settings, name));
  }

  @Bean
  DockerHealth dockerHealthIndicator(DockerApi docker) {
    return new DockerHealth(docker);
  }
}
