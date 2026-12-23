package com.kbi.factory.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.McpClients;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The limit of the MCP endpoint at its configured default. */
@SpringBootTest(
    classes = FactoryApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "factory.features.projects=true",
      "factory.features.runs=true",
      "factory.features.mcp=true",
      "factory.runs.worker=false",
      "factory.storage.purge-cron=-",
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.token-uri=http://127.0.0.1:1/token",
      "factory.identity.admin-uri=http://127.0.0.1:1/admin",
      "factory.identity.client-secret=test-secret"
    })
class McpRateLimitIT {

  @LocalServerPort private int port;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Database.shared().register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
  }

  @Test
  @Tag("RES-010")
  void refusesTheRequestAfterTheLimitOfOneMinute() throws Exception {
    URI server = URI.create("http://localhost:" + port + "/mcp/projects/" + UUID.randomUUID());
    // Requests without a token count as well: the limit comes before authentication.
    for (int request = 1; request <= 120; request++) {
      assertThat(McpClients.discover(server, Map.of()).statusCode())
          .as("#" + request)
          .isEqualTo(401);
    }

    // A forwarding header does not change which address is counted.
    HttpResponse<String> refused =
        McpClients.discover(server, Map.of("X-Forwarded-For", "203.0.113.7"));

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(Long.parseLong(refused.headers().firstValue("Retry-After").orElseThrow()))
        .isBetween(1L, 61L);
    assertThat(refused.body()).contains("RATE_LIMITED");
  }
}
