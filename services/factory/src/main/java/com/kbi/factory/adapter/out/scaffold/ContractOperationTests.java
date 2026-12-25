package com.kbi.factory.adapter.out.scaffold;

import com.kbi.factory.application.port.out.ApiTestGenerator;
import com.kbi.factory.domain.model.SourceFile;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The data of the API tests: for each operation of the contract one valid request. The starter's
 * test harness reads it, so nothing of the contract ever becomes code.
 */
public final class ContractOperationTests implements ApiTestGenerator {

  private static final String PATH = "api-tests/src/test/resources/operations.json";

  private static final List<String> METHODS =
      List.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

  private final YAMLMapper yaml = YAMLMapper.builder().build();
  private final JsonMapper json = JsonMapper.builder().build();

  @Override
  public SourceFile tests(String openApi) {
    JsonNode contract = yaml.readTree(openApi);
    ContractSamples samples = new ContractSamples(json, contract);
    String base = basePath(contract);
    List<Test> tests = new ArrayList<>();
    for (String path : new TreeSet<>(contract.path("paths").propertyNames())) {
      JsonNode item = samples.resolve(contract.path("paths").path(path));
      METHODS.stream()
          .filter(item::has)
          .forEach(method -> tests.add(test(samples, contract, new Target(base, path, method))));
    }
    // A line feed, whatever the platform: the same contract gives the same bytes.
    DefaultIndenter indent = new DefaultIndenter("  ", "\n");
    String text =
        json.writer()
            .with(new DefaultPrettyPrinter().withObjectIndenter(indent).withArrayIndenter(indent))
            .writeValueAsString(tests);
    return new SourceFile(PATH, text + "\n");
  }

  private Test test(ContractSamples samples, JsonNode contract, Target target) {
    JsonNode item = samples.resolve(contract.path("paths").path(target.path()));
    JsonNode operation = item.path(target.method());
    String uri = target.base() + target.path();
    StringBuilder query = new StringBuilder();
    Map<String, String> headers = new LinkedHashMap<>();
    boolean plain = true;
    for (JsonNode parameter : parameters(samples, item, operation)) {
      String name = parameter.path("name").asString("");
      String in = parameter.path("in").asString("");
      boolean inPath = "path".equals(in);
      if (!inPath && !parameter.path("required").asBoolean(false)) {
        continue;
      }
      plain = false;
      String value = value(samples, parameter);
      if (inPath) {
        uri = uri.replace("{" + name + "}", encoded(value));
      } else if ("query".equals(in)) {
        query.append(query.isEmpty() ? '?' : '&').append(encoded(name)).append('=');
        query.append(encoded(value));
      } else if ("header".equals(in)) {
        headers.put(name, value);
      }
    }
    String body = body(samples, operation, headers);
    JsonNode security =
        operation.has("security") ? operation.get("security") : contract.path("security");
    // Every operation needs a token unless the contract opens it with an empty list.
    boolean secured = !(security.isArray() && security.isEmpty());
    boolean succeeds = plain && "get".equals(target.method()) && answersSuccess(operation);
    String method = target.method().toUpperCase(Locale.ROOT);
    return new Test(
        method + " " + target.path(),
        method,
        uri + query,
        headers,
        body,
        scopes(security),
        secured,
        succeeds);
  }

  /** The parameters of the path and the operation; the operation's replace the path's. */
  private static Collection<JsonNode> parameters(
      ContractSamples samples, JsonNode item, JsonNode operation) {
    Map<String, JsonNode> parameters = new LinkedHashMap<>();
    for (JsonNode node : List.of(item, operation)) {
      for (JsonNode declared : node.path("parameters")) {
        JsonNode parameter = samples.resolve(declared);
        parameters.put(
            parameter.path("in").asString("") + " " + parameter.path("name").asString(""),
            parameter);
      }
    }
    return parameters.values();
  }

  private static String value(ContractSamples samples, JsonNode parameter) {
    JsonNode value =
        parameter.has("example")
            ? parameter.get("example")
            : samples.sample(parameter.path("schema"));
    if (value.isArray()) {
      value = value.path(0);
    }
    return value.isString() ? value.asString("") : value.toString();
  }

  private @Nullable String body(
      ContractSamples samples, JsonNode operation, Map<String, String> headers) {
    JsonNode content = samples.resolve(operation.path("requestBody")).path("content");
    for (String type : content.propertyNames()) {
      if (type.contains("json")) {
        headers.put("Content-Type", type);
        JsonNode media = content.path(type);
        JsonNode sample =
            media.has("example") ? media.get("example") : samples.sample(media.path("schema"));
        return json.writeValueAsString(sample);
      }
    }
    return null;
  }

  private static boolean answersSuccess(JsonNode operation) {
    return operation.path("responses").propertyNames().stream()
        .anyMatch(status -> status.startsWith("2"));
  }

  /** The scopes the operation asks for, which the token of the tests then carries. */
  private static List<String> scopes(JsonNode security) {
    TreeSet<String> scopes = new TreeSet<>();
    for (JsonNode requirement : security) {
      requirement.forEach(named -> named.forEach(scope -> scopes.add(scope.asString(""))));
    }
    return List.copyOf(scopes);
  }

  /** The path part of the first server, under which the contract's paths are served. */
  private static String basePath(JsonNode contract) {
    String url = contract.path("servers").path(0).path("url").asString("");
    if (url.isEmpty() || url.contains("{")) {
      return "";
    }
    String path = URI.create(url).getPath();
    return path == null ? "" : withoutTrailingSlashes(path);
  }

  private static String withoutTrailingSlashes(String path) {
    int end = path.length();
    while (end > 0 && path.charAt(end - 1) == '/') {
      end--;
    }
    return path.substring(0, end);
  }

  private static String encoded(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }

  private record Target(String base, String path, String method) {}

  /** One test; the harness's {@code Operation} reads these names. */
  private record Test(
      String name,
      String method,
      String uri,
      Map<String, String> headers,
      @Nullable String body,
      List<String> scopes,
      boolean secured,
      boolean succeeds) {}
}
