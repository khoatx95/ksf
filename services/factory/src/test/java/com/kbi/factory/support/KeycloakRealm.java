package com.kbi.factory.support;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Keycloak of the deployment with the realm file it imports, and a person's browser for the
 * authorization code flow with PKCE.
 */
public final class KeycloakRealm {

  private static final String IMAGE =
      "quay.io/keycloak/keycloak:26.8.4"
          + "@sha256:787cf57bff6f1b363a17e15bb87e08b9807159c67c22dc643cf794b740157504";
  private static final String CLIENT_SECRET = "test-only-provisioner-secret";
  private static final String RUNNER_SECRET = "test-only-sandbox-runner-secret";
  private static final String ADMIN_PASSWORD = "test-only-admin";
  private static final String REDIRECT = "http://127.0.0.1:7777/callback";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final GenericContainer<?> container =
      new GenericContainer<>(DockerImageName.parse(IMAGE))
          .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
          .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PASSWORD)
          .withEnv("KEYCLOAK_FACTORY_CLIENT_SECRET", CLIENT_SECRET)
          .withEnv("KEYCLOAK_SANDBOX_RUNNER_CLIENT_SECRET", RUNNER_SECRET)
          .withEnv("KEYCLOAK_FACTORY_CONSOLE_URL", "http://localhost:8080")
          .withEnv("JAVA_OPTS_KC_HEAP", "-Xms128m -Xmx384m")
          .withCopyFileToContainer(
              MountableFile.forHostPath(Path.of("../../deploy/local/keycloak/factory-realm.json")),
              "/opt/keycloak/data/import/factory-realm.json")
          .withCommand("start-dev", "--import-realm")
          .withExposedPorts(8080)
          .waitingFor(
              Wait.forHttp("/realms/factory/.well-known/openid-configuration")
                  .forPort(8080)
                  .withStartupTimeout(Duration.ofMinutes(4)));

  private static @Nullable KeycloakRealm shared;

  private KeycloakRealm() {
    container.start();
  }

  /** The Keycloak of the tests of one JVM, started on first use. */
  public static synchronized KeycloakRealm shared() {
    KeycloakRealm started = shared;
    if (started == null) {
      started = new KeycloakRealm();
      shared = started;
    }
    return started;
  }

  private String base() {
    return "http://localhost:" + container.getMappedPort(8080);
  }

  /** The issuer of the realm's tokens. */
  public String issuer() {
    return base() + "/realms/factory";
  }

  /** Points the application at this realm. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("factory.security.issuer", this::issuer);
    registry.add("factory.security.audience", () -> "factory-api");
    registry.add("factory.security.jwk-set-uri", () -> endpoint("certs"));
    registry.add("factory.identity.token-uri", () -> endpoint("token"));
    registry.add("factory.identity.admin-uri", () -> base() + "/admin/realms/factory");
    registry.add("factory.identity.client-secret", () -> CLIENT_SECRET);
  }

  private String endpoint(String name) {
    return issuer() + "/protocol/openid-connect/" + name;
  }

  /** Creates a person with a password; returns their subject. */
  public String createUser(String username, String password) throws Exception {
    Map<String, Object> user =
        Map.of(
            "username",
            username,
            "enabled",
            true,
            "emailVerified",
            true,
            "email",
            username + "@example.test",
            "firstName",
            "Test",
            "lastName",
            "Person",
            "credentials",
            List.of(Map.of("type", "password", "value", password, "temporary", false)));
    HttpResponse<String> created =
        send(
            admin("/users")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(user))));
    String location = created.headers().firstValue("Location").orElseThrow();
    return location.substring(location.lastIndexOf('/') + 1);
  }

  /** The realm's settings. */
  public JsonNode realm() throws Exception {
    return JSON.readTree(send(admin("")).body());
  }

  /** The names of the scopes a client's tokens always have. */
  public List<String> defaultScopes(String clientId) throws Exception {
    String id =
        JSON.readTree(send(admin("/clients?clientId=" + clientId)).body())
            .get(0)
            .get("id")
            .asString();
    List<String> names = new ArrayList<>();
    for (JsonNode scope :
        JSON.readTree(send(admin("/clients/" + id + "/default-client-scopes")).body())) {
      names.add(scope.get("name").asString());
    }
    return names;
  }

  private HttpRequest.Builder admin(String path) throws Exception {
    HttpResponse<String> token =
        send(
            form(
                base() + "/realms/master/protocol/openid-connect/token",
                Map.of(
                    "grant_type", "password",
                    "client_id", "admin-cli",
                    "username", "admin",
                    "password", ADMIN_PASSWORD)));
    return HttpRequest.newBuilder(URI.create(base() + "/admin/realms/factory" + path))
        .header(
            "Authorization",
            "Bearer " + JSON.readTree(token.body()).get("access_token").asString());
  }

  /** The status of a client that tries to register itself without a credential. */
  public int registerClientAnonymously() throws Exception {
    return send(HttpRequest.newBuilder(
                URI.create(issuer() + "/clients-registrations/openid-connect"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString("{\"redirect_uris\":[\"" + REDIRECT + "\"]}")))
        .statusCode();
  }

  /** Where the authorization endpoint sends a request of the agent client without PKCE. */
  public String authorizeWithoutPkce() throws Exception {
    String query =
        encode(
            Map.of(
                "response_type", "code",
                "client_id", "factory-agent",
                "redirect_uri", REDIRECT,
                "scope", "openid"));
    return send(HttpRequest.newBuilder(URI.create(endpoint("auth") + "?" + query)))
        .headers()
        .firstValue("Location")
        .orElse("");
  }

  /** Whether signing in with this password ends on a page instead of going on. */
  public boolean signInRefused(String username, String password, String scope) throws Exception {
    Browser browser = new Browser();
    HttpResponse<String> login = browser.open(authorization(scope, challenge(verifier())));
    HttpResponse<String> answer =
        browser.submit(login, Map.of("username", username, "password", password));
    return answer.statusCode() == 200 && answer.body().contains("name=\"password\"");
  }

  /** The person signs in, consents, and the client exchanges the code. */
  public Tokens signIn(String username, String password, String scope) throws Exception {
    String verifier = verifier();
    Browser browser = new Browser();
    HttpResponse<String> login = browser.open(authorization(scope, challenge(verifier)));
    HttpResponse<String> consent =
        browser.follow(browser.submit(login, Map.of("username", username, "password", password)));
    String consentPage = consent.body();
    HttpResponse<String> answer = consent;
    if (consent.statusCode() == 200) {
      Matcher hidden =
          Pattern.compile("type=\"hidden\" name=\"([^\"]+)\" value=\"([^\"]*)\"")
              .matcher(consentPage);
      Map<String, String> fields = new LinkedHashMap<>();
      while (hidden.find()) {
        fields.put(hidden.group(1), hidden.group(2));
      }
      fields.put("accept", "Yes");
      answer = browser.follow(browser.submit(consent, fields));
    }
    String location = answer.headers().firstValue("Location").orElseThrow();
    Matcher code = Pattern.compile("[?&]code=([^&]+)").matcher(location);
    if (!code.find()) {
      throw new IllegalStateException("No authorization code: " + location);
    }
    return tokens(
            Map.of(
                "grant_type",
                "authorization_code",
                "client_id",
                "factory-agent",
                "redirect_uri",
                REDIRECT,
                "code",
                code.group(1),
                "code_verifier",
                verifier),
            consentPage)
        .orElseThrow();
  }

  /** New tokens from the refresh token; empty when it is refused. */
  public Optional<Tokens> refresh(Tokens tokens) throws Exception {
    return tokens(
        Map.of(
            "grant_type", "refresh_token",
            "client_id", "factory-agent",
            "refresh_token", tokens.refreshToken()),
        tokens.consentPage());
  }

  /** Revokes the refresh token, as a client or a person does. */
  public void revoke(Tokens tokens) throws Exception {
    send(
        form(
            endpoint("revoke"),
            Map.of("client_id", "factory-agent", "token", tokens.refreshToken())));
  }

  private Optional<Tokens> tokens(Map<String, String> grant, String consentPage) throws Exception {
    HttpResponse<String> response = send(form(endpoint("token"), grant));
    if (response.statusCode() != 200) {
      return Optional.empty();
    }
    JsonNode body = JSON.readTree(response.body());
    return Optional.of(
        new Tokens(
            body.get("access_token").asString(),
            body.get("refresh_token").asString(),
            consentPage));
  }

  private String authorization(String scope, String challenge) {
    return endpoint("auth")
        + "?"
        + encode(
            Map.of(
                "response_type",
                "code",
                "client_id",
                "factory-agent",
                "redirect_uri",
                REDIRECT,
                "scope",
                ("openid " + scope).strip(),
                "state",
                UUID.randomUUID().toString(),
                "code_challenge",
                challenge,
                "code_challenge_method",
                "S256"));
  }

  private static String verifier() {
    return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
  }

  private static String challenge(String verifier) throws NoSuchAlgorithmException {
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8));
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
  }

  private static HttpRequest.Builder form(String url, Map<String, String> fields) {
    return HttpRequest.newBuilder(URI.create(url))
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(encode(fields)));
  }

  private static String encode(Map<String, String> fields) {
    return fields.entrySet().stream()
        .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), UTF_8))
        .collect(Collectors.joining("&"));
  }

  private static HttpResponse<String> send(HttpRequest.Builder request)
      throws IOException, InterruptedException {
    try (HttpClient http = HttpClient.newHttpClient()) {
      return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  /**
   * The tokens of one sign-in.
   *
   * @param consentPage what the person was asked to consent to
   */
  public record Tokens(String accessToken, String refreshToken, String consentPage) {

    /** The header an agent sends. */
    public Map<String, String> header() {
      return Map.of("Authorization", "Bearer " + accessToken);
    }

    /** The claims of the access token, unverified. */
    public JsonNode claims() {
      int start = accessToken.indexOf('.') + 1;
      String payload = accessToken.substring(start, accessToken.indexOf('.', start));
      return JSON.readTree(Base64.getUrlDecoder().decode(payload));
    }
  }

  /** Keeps cookies as a browser does, including Secure ones over plain HTTP to localhost. */
  private static final class Browser {

    private final Map<String, String> cookies = new LinkedHashMap<>();

    HttpResponse<String> open(String url) throws IOException, InterruptedException {
      return exchange(HttpRequest.newBuilder(URI.create(url)));
    }

    /** Posts the fields to the form of the page. */
    HttpResponse<String> submit(HttpResponse<String> page, Map<String, String> fields)
        throws IOException, InterruptedException {
      Matcher action = Pattern.compile("action=\"([^\"]+)\"").matcher(page.body());
      if (!action.find()) {
        throw new IllegalStateException("No form: " + page.body());
      }
      URI target = page.uri().resolve(action.group(1).replace("&amp;", "&"));
      return exchange(form(target.toString(), fields));
    }

    /** Follows redirects within the provider; stops at the client's redirect URI. */
    HttpResponse<String> follow(HttpResponse<String> response)
        throws IOException, InterruptedException {
      HttpResponse<String> current = response;
      String location = current.headers().firstValue("Location").orElse(null);
      while (location != null && !location.startsWith(REDIRECT)) {
        current = open(current.uri().resolve(location).toString());
        location = current.headers().firstValue("Location").orElse(null);
      }
      return current;
    }

    private HttpResponse<String> exchange(HttpRequest.Builder request)
        throws IOException, InterruptedException {
      if (!cookies.isEmpty()) {
        request.header(
            "Cookie",
            cookies.entrySet().stream()
                .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                .collect(Collectors.joining("; ")));
      }
      HttpResponse<String> response = send(request);
      for (String header : response.headers().allValues("Set-Cookie")) {
        String pair = header.split(";", 2)[0];
        int equals = pair.indexOf('=');
        cookies.put(pair.substring(0, equals), Objects.requireNonNull(pair.substring(equals + 1)));
      }
      return response;
    }
  }
}
