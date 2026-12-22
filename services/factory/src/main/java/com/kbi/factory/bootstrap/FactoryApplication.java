package com.kbi.factory.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Entry point. Only {@code bootstrap} is scanned: every other class is wired here explicitly. */
@SpringBootApplication
@ConfigurationPropertiesScan("com.kbi.factory.bootstrap.properties")
public class FactoryApplication {

  /** Starts the service. */
  public static void main(String[] args) {
    SpringApplication.run(FactoryApplication.class, args);
  }
}
