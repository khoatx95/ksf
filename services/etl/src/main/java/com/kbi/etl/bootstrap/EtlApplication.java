package com.kbi.etl.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Entry point. Only {@code bootstrap} is scanned: every other class is wired here explicitly. */
@SpringBootApplication
@ConfigurationPropertiesScan("com.kbi.etl.bootstrap.properties")
public class EtlApplication {

  /** Starts the service. */
  public static void main(String[] args) {
    SpringApplication.run(EtlApplication.class, args);
  }
}
