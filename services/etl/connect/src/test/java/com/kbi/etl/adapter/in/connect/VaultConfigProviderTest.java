package com.kbi.etl.adapter.in.connect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.kafka.common.config.ConfigException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VaultConfigProviderTest {

  private final List<String> requests = new CopyOnWriteArrayList<>();
  private final VaultConfigProvider provider = new VaultConfigProvider();
  private HttpServer vault = create();

  private static HttpServer create() {
    try {
      return HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  @BeforeEach
  void start() {
    vault.createContext("/", this::answer);
    vault.start();
    provider.configure(
        Map.of("address", "http://localhost:" + vault.getAddress().getPort(), "secret.id", "s\"1"));
  }

  @AfterEach
  void stop() {
    provider.close();
    vault.stop(0);
  }

  private void answer(HttpExchange exchange) throws IOException {
    try (exchange) {
      String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      String path = exchange.getRequestURI().getPath();
      requests.add(path + " " + body);
      boolean isSignedIn = "t-1".equals(exchange.getRequestHeaders().getFirst("X-Vault-Token"));
      String reply = "";
      if (path.endsWith("/login")) {
        reply = "{\"auth\":{\"client_token\":\"t-1\"}}";
      } else if (path.endsWith("/captures/shop") && isSignedIn) {
        reply = "{\"data\":{\"data\":{\"username\":\"u\",\"password\":\"p\"}}}";
      }
      byte[] bytes =
          (reply.isEmpty() ? "{\"errors\":[\"hint\"]}" : reply).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(reply.isEmpty() ? 403 : 200, bytes.length);
      exchange.getResponseBody().write(bytes);
    }
  }

  @Test
  void readsTheFieldsThatAreAskedFor() {
    assertThat(provider.get("etl/captures/shop", Set.of("password")).data())
        .containsExactly(Map.entry("password", "p"));
    assertThat(requests)
        .containsExactly(
            "/v1/auth/approle/login {\"role_id\":\"etl-connect\",\"secret_id\":\"s\\\"1\"}",
            "/v1/secret/data/etl/captures/shop ");
  }

  @Test
  void saysNothingOfTheAnswerWhenItIsRefused() {
    assertThatThrownBy(() -> provider.get("etl/other"))
        .isInstanceOf(ConfigException.class)
        .hasMessage("Vault answered 403 on reading etl/other");
  }

  @Test
  void failsWhenVaultIsAway() {
    vault.stop(0);
    assertThatThrownBy(() -> provider.get("etl/captures/shop"))
        .isInstanceOf(ConfigException.class)
        .hasMessage("Vault cannot be reached for signing in to Vault");
  }

  @Test
  void needsAnAddressAndSecret() {
    try (VaultConfigProvider other = new VaultConfigProvider()) {
      assertThatThrownBy(() -> other.configure(Map.of("address", "http://vault")))
          .hasMessageContaining("secret.id");
    }
  }
}
