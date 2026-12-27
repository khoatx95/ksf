package com.kbi.etl.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.test.context.DynamicPropertyRegistry;
import tools.jackson.databind.json.JsonMapper;

/** The part of Keycloak's Admin REST API that the shares use, with the scopes of clients. */
public final class RealmStub {

  private static final Pattern CLIENT =
      Pattern.compile("/admin/clients/([^/]+)/(default|optional)-client-scopes(?:/([^/]+))?");

  private final JsonMapper json = new JsonMapper();
  private final HttpServer server;
  private final Map<String, String> scopes = new ConcurrentHashMap<>();
  private final Map<String, Set<String>> given = new ConcurrentHashMap<>();
  private volatile boolean isDown;

  /** Starts a realm without clients. */
  public RealmStub() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.createContext("/", this::answer);
    server.start();
  }

  /** Adds a client that has the scopes. */
  public void client(String name, String... names) {
    given.put(name + "/default", ConcurrentHashMap.newKeySet());
    given.put(name + "/optional", ConcurrentHashMap.newKeySet());
    for (String scope : names) {
      scopes.put("id-of-" + scope, scope);
      set(name + "/default").add("id-of-" + scope);
    }
  }

  /** The scopes that the client has now. */
  public Set<String> scopes(String client) {
    return set(client + "/default").stream()
        .map(id -> Objects.requireNonNull(scopes.get(id)))
        .collect(Collectors.toSet());
  }

  /** Whether every answer is 503. */
  public void down(boolean isDown) {
    this.isDown = isDown;
  }

  /** Points the application at it. */
  public void register(DynamicPropertyRegistry registry) {
    String url = "http://127.0.0.1:" + server.getAddress().getPort();
    registry.add("etl.sharing.keycloak.token-uri", () -> url + "/token");
    registry.add("etl.sharing.keycloak.admin-uri", () -> url + "/admin");
    registry.add("etl.sharing.keycloak.client-id", () -> "etl-provisioner");
    registry.add("etl.sharing.keycloak.client-secret", () -> "secret");
  }

  private Set<String> set(String key) {
    return Objects.requireNonNull(given.get(key));
  }

  private void answer(HttpExchange exchange) throws IOException {
    try (exchange) {
      Object body = isDown ? null : body(exchange);
      byte[] bytes = json.writeValueAsBytes(body);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(isDown ? 503 : 200, bytes.length);
      exchange.getResponseBody().write(bytes);
    }
  }

  private Object body(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    boolean isRead = "GET".equals(exchange.getRequestMethod());
    if ("/token".equals(path)) {
      return Map.of("access_token", "token");
    }
    if ("/admin/clients".equals(path)) {
      String name = exchange.getRequestURI().getQuery().replace("clientId=", "");
      return given.containsKey(name + "/default") ? List.of(Map.of("id", name)) : List.of();
    }
    if ("/admin/client-scopes".equals(path)) {
      if (!isRead) {
        String name = json.readTree(exchange.getRequestBody()).required("name").asString();
        scopes.put("id-of-" + name, name);
      }
      return entries(scopes.keySet());
    }
    Matcher client = CLIENT.matcher(path);
    if (!client.matches()) {
      throw new IllegalStateException(path);
    }
    Set<String> its = set(client.group(1) + "/" + client.group(2));
    if (isRead) {
      return entries(its);
    }
    String scope = Objects.requireNonNull(client.group(3));
    return "PUT".equals(exchange.getRequestMethod()) ? its.add(scope) : its.remove(scope);
  }

  private List<Map<String, String>> entries(Set<String> ids) {
    return ids.stream()
        .map(id -> Map.of("id", id, "name", Objects.requireNonNull(scopes.get(id))))
        .toList();
  }
}
