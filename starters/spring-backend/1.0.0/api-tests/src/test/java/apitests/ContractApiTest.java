package apitests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * One test for each operation of api/openapi.yaml: a route serves it, it answers as the contract
 * declares, and it refuses a caller without a token.
 */
class ContractApiTest {

  private static final HttpClient HTTP = HttpClient.newHttpClient();

  private static final OpenApiInteractionValidator CONTRACT =
      OpenApiInteractionValidator.createForSpecificationUrl("../api/openapi.yaml").build();

  private static @Nullable TestIdentity identity;
  private static @Nullable Product product;

  @BeforeAll
  static void startProduct() throws IOException, InterruptedException, JOSEException {
    TestIdentity started = TestIdentity.start();
    identity = started;
    product = Product.start(started, HTTP);
  }

  @AfterAll
  static void stopProduct() {
    if (product != null) {
      product.close();
    }
    if (identity != null) {
      identity.close();
    }
  }

  @TestFactory
  Stream<DynamicTest> operations() throws IOException {
    try (InputStream file =
        Objects.requireNonNull(ContractApiTest.class.getResourceAsStream("/operations.json"))) {
      List<Operation> operations =
          new ObjectMapper().readValue(file, new TypeReference<List<Operation>>() {});
      return operations.stream()
          .map(operation -> dynamicTest(operation.name(), () -> verify(operation)));
    }
  }

  private static void verify(Operation operation)
      throws IOException, InterruptedException, JOSEException {
    String token = Objects.requireNonNull(identity).token(operation.scopes());
    URI uri = Objects.requireNonNull(product).uri(operation.uri());
    assertTrue(
        allows(uri, token, operation.method()),
        () -> "No route serves " + operation.name() + " yet");

    HttpResponse<String> response =
        send(request(operation, uri).header("Authorization", "Bearer " + token));
    assertTrue(response.statusCode() < 500, () -> "Failed with status " + response.statusCode());
    if (operation.succeeds()) {
      // A declared 403 or 404 may follow from data and rights that these tests cannot know.
      assertTrue(
          response.statusCode() / 100 == 2 || List.of(403, 404).contains(response.statusCode()),
          () -> "A valid request: " + response.statusCode() + " " + response.body());
    }
    assertEquals(List.of(), violations(operation, response), "The contract");

    if (operation.secured()) {
      assertEquals(401, send(request(operation, uri)).statusCode(), "Without a token");
    }
  }

  /** Whether a controller maps the method on the path, as the answer to OPTIONS tells. */
  private static boolean allows(URI uri, String token, String method)
      throws IOException, InterruptedException {
    HttpResponse<String> options =
        send(
            HttpRequest.newBuilder(uri)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Authorization", "Bearer " + token));
    return options.headers().allValues("Allow").stream()
        .flatMap(value -> Stream.of(value.split(",")))
        .anyMatch(allowed -> allowed.strip().equals(method));
  }

  private static HttpRequest.Builder request(Operation operation, URI uri) {
    String body = operation.body();
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri)
            .method(
                operation.method(),
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    operation.headers().forEach(request::header);
    return request;
  }

  private static HttpResponse<String> send(HttpRequest.Builder request)
      throws IOException, InterruptedException {
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static List<String> violations(Operation operation, HttpResponse<String> response) {
    SimpleResponse.Builder received = new SimpleResponse.Builder(response.statusCode());
    response.headers().map().forEach(received::withHeader);
    if (!response.body().isEmpty()) {
      received.withBody(response.body());
    }
    URI uri = response.uri();
    return CONTRACT
        .validateResponse(
            uri.getRawPath(), Request.Method.valueOf(operation.method()), received.build())
        .getMessages()
        .stream()
        .map(message -> message.getKey() + ": " + message.getMessage())
        .toList();
  }
}
