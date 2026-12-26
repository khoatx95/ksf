package com.kbi.etl.adapter.in.connect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.apache.kafka.common.config.ConfigData;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.config.provider.ConfigProvider;

/**
 * Reads the credentials of sources from Vault when a connector starts, so that the configuration
 * that Connect stores and shows holds only their paths: {@code ${vault:etl/sources/shop:password}}.
 */
public final class VaultConfigProvider implements ConfigProvider {

  private static final Duration PATIENCE = Duration.ofSeconds(10);
  private static final String ROLE = "etl-connect";

  private final ObjectMapper json = new ObjectMapper();
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(PATIENCE).build();
  private String address = "";
  private String secretId = "";

  @Override
  public void configure(Map<String, ?> settings) {
    address = required(settings, "address");
    secretId = required(settings, "secret.id");
  }

  private static String required(Map<String, ?> settings, String name) {
    Object value = settings.get(name);
    if (value == null || value.toString().isBlank()) {
      throw new ConfigException("The Vault config provider needs the parameter " + name);
    }
    return value.toString();
  }

  @Override
  public ConfigData get(String path) {
    String login = "{\"role_id\":\"" + ROLE + "\",\"secret_id\":" + quoted(secretId) + "}";
    String token =
        call(
                HttpRequest.newBuilder(URI.create(address + "/v1/auth/approle/login"))
                    .POST(HttpRequest.BodyPublishers.ofString(login)),
                "signing in to Vault")
            .at("/auth/client_token")
            .asText();
    JsonNode fields =
        call(
                HttpRequest.newBuilder(URI.create(address + "/v1/secret/data/" + path))
                    .header("X-Vault-Token", token),
                "reading " + path)
            .at("/data/data");
    Map<String, String> values = new HashMap<>();
    fields.properties().forEach(field -> values.put(field.getKey(), field.getValue().asText()));
    return new ConfigData(values);
  }

  @Override
  public ConfigData get(String path, Set<String> keys) {
    Map<String, String> values = new HashMap<>(get(path).data());
    values.keySet().retainAll(keys);
    return new ConfigData(values);
  }

  private String quoted(String text) {
    return json.getNodeFactory().textNode(text).toString();
  }

  private JsonNode call(HttpRequest.Builder request, String purpose) {
    try {
      HttpResponse<String> answer =
          http.send(request.timeout(PATIENCE).build(), HttpResponse.BodyHandlers.ofString());
      if (answer.statusCode() != 200) {
        // Never the body: it can hold what was asked for.
        throw new ConfigException("Vault answered " + answer.statusCode() + " on " + purpose);
      }
      return json.readTree(answer.body());
    } catch (IOException e) {
      throw failure(purpose, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw failure(purpose, e);
    }
  }

  private static ConfigException failure(String purpose, Exception cause) {
    ConfigException failure = new ConfigException("Vault cannot be reached for " + purpose);
    failure.initCause(cause);
    return failure;
  }

  @Override
  public void close() {
    http.close();
  }
}
