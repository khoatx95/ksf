package com.kbi.sandbox.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Entry point. Only {@code bootstrap} is scanned: every other class is wired here explicitly. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class SandboxRunnerApplication {

  /** Starts the service. */
  public static void main(String[] args) {
    SpringApplication.run(SandboxRunnerApplication.class, args);
  }
}
