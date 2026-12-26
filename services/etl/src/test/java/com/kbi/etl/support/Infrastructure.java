package com.kbi.etl.support;

import org.springframework.test.context.DynamicPropertyRegistry;

/** The systems that every integration test needs, at the images of the deployment. */
public final class Infrastructure {

  private Infrastructure() {}

  /** Points the application at the shared systems. */
  public static void register(DynamicPropertyRegistry registry) {
    register(registry, Database.shared());
  }

  /** Points the application at the shared systems but a database of its own. */
  public static void register(DynamicPropertyRegistry registry, Database database) {
    database.register(registry);
    TokenIssuer.shared().register(registry);
    VaultServer.shared().register(registry);
  }
}
