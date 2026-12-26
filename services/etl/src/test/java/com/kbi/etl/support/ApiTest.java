package com.kbi.etl.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.bootstrap.EtlApplication;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole application on MockMvc, with the real database, Vault and token validation. */
@SpringBootTest(
    classes = EtlApplication.class,
    properties = {
      "etl.features.source-registry=true",
      "etl.features.orchestrator=true",
      "etl.orchestrator.plan-interval=200ms",
      "etl.orchestrator.poll-interval=50ms",
      "etl.orchestrator.retry-delay=10ms",
      "etl.vault.refresh-after=1s",
      "etl.sources.allowed-hosts=api.example.com,*.example.org,*.localhost,mqtt.internal"
    })
@AutoConfigureMockMvc
@AutoConfigureMetrics
@AutoConfigureTracing(export = false)
public abstract class ApiTest {

  @Autowired protected MockMvc mvc;
  @Autowired protected JsonMapper json;

  protected final TokenIssuer issuer = TokenIssuer.shared();
  protected final Database database = Database.shared();

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Infrastructure.register(registry);
  }

  /** A name no other test uses, so tests do not depend on each other. */
  protected static String unique(String prefix) {
    return prefix + "-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
  }

  /** A token of an administrator. */
  protected String admin() {
    return issuer.token(unique("admin"), "administrator");
  }

  /** A token of an operator. */
  protected String operator() {
    return issuer.token(unique("operator"), "operator");
  }

  /** A token of a reader. */
  protected String reader() {
    return issuer.token(unique("reader"));
  }

  /** Sends the request with the token. */
  protected ResultActions perform(MockHttpServletRequestBuilder request, String token)
      throws Exception {
    return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  /** Sends a JSON body with POST. */
  protected ResultActions postJson(String token, String path, String body) throws Exception {
    return perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body), token);
  }

  /** Sends a JSON body with PUT. */
  protected ResultActions putJson(String token, String path, String body) throws Exception {
    return perform(put(path).contentType(MediaType.APPLICATION_JSON).content(body), token);
  }

  /** Reads a path. */
  protected ResultActions getPath(String token, String path) throws Exception {
    return perform(get(path), token);
  }

  /** The definition of a REST source with the changes, as JSON; a null value removes a field. */
  protected static String definition(String... changes) {
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("type", "\"REST_API\"");
    fields.put("endpoint", "\"https://api.example.com/v1/orders\"");
    fields.put("dataset", "\"orders\"");
    fields.put("schedule", "\"0 * * * *\"");
    fields.put("owner", "\"data-team@example.com\"");
    fields.put("orderingKey", "\"id\"");
    fields.put("classification", "\"INTERNAL\"");
    fields.put("enabled", "true");
    for (int i = 0; i < changes.length; i += 2) {
      if ("null".equals(changes[i + 1])) {
        fields.remove(changes[i]);
      } else {
        fields.put(changes[i], changes[i + 1]);
      }
    }
    return fields.entrySet().stream()
        .map(field -> "\"" + field.getKey() + "\":" + field.getValue())
        .collect(Collectors.joining(",", "{", "}"));
  }

  /** Asks to register a source. */
  protected ResultActions register(String token, String name, String definition) throws Exception {
    return postJson(
        token, "/v1/sources", "{\"name\":\"" + name + "\",\"definition\":" + definition + "}");
  }

  /** Registers a source and returns its name. */
  protected String registered(String prefix, String... changes) throws Exception {
    String name = unique(prefix);
    register(admin(), name, definition(changes)).andExpect(status().isCreated());
    return name;
  }

  /** Asks to change a source. */
  protected ResultActions change(String token, String name, int version, String definition)
      throws Exception {
    return putJson(
        token,
        "/v1/sources/" + name,
        "{\"version\":" + version + ",\"definition\":" + definition + "}");
  }

  /** The response body as JSON. */
  protected JsonNode body(MvcResult result) throws Exception {
    return json.readTree(result.getResponse().getContentAsString());
  }
}
