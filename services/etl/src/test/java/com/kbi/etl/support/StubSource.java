package com.kbi.etl.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** An API over HTTPS that a test programs, with a certificate that only the tests trust. */
public final class StubSource implements AutoCloseable {

  /** What the stub received; {@code at} is the time in nanoseconds. */
  public record Call(String method, URI uri, Map<String, String> headers, String body, long at) {

    /** The value of a query parameter. */
    public Optional<String> parameter(String name) {
      String query = uri.getRawQuery();
      return query == null
          ? Optional.empty()
          : Arrays.stream(query.split("&", -1))
              .map(pair -> pair.split("=", 2))
              .filter(pair -> pair[0].equals(name))
              .map(pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8))
              .findFirst();
    }
  }

  /** What the stub answers. */
  public record Reply(int status, String body, Map<String, String> headers) {

    /** A successful answer. */
    public static Reply json(String body) {
      return new Reply(200, body, Map.of("Content-Type", "application/json"));
    }

    /** An answer without a body. */
    public static Reply status(int status, String... headers) {
      Map<String, String> map = new HashMap<>();
      for (int i = 0; i < headers.length; i += 2) {
        map.put(headers[i], headers[i + 1]);
      }
      return new Reply(status, "", map);
    }
  }

  private static final char[] PASSWORD = "changeit".toCharArray();
  private static final Path STORE = createStore();

  private final HttpsServer server;
  private final List<Call> calls = Collections.synchronizedList(new ArrayList<>());
  private final ExecutorService threads = Executors.newFixedThreadPool(8);

  /** Starts a server that answers with the function. */
  public StubSource(Function<Call, Reply> answers) {
    try {
      KeyStore keys = KeyStore.getInstance(STORE.toFile(), PASSWORD);
      KeyManagerFactory managers =
          KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
      managers.init(keys, PASSWORD);
      SSLContext context = SSLContext.getInstance("TLS");
      context.init(managers.getKeyManagers(), null, null);
      server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      server.setHttpsConfigurator(new HttpsConfigurator(context));
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
    server.setExecutor(threads);
    server.createContext("/", exchange -> answer(exchange, answers));
    server.start();
  }

  private void answer(HttpExchange exchange, Function<Call, Reply> answers) throws IOException {
    try (exchange) {
      Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, values.getFirst()));
      Call call =
          new Call(
              exchange.getRequestMethod(),
              exchange.getRequestURI(),
              headers,
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
              System.nanoTime());
      calls.add(call);
      Reply reply = answers.apply(call);
      byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
      reply.headers().forEach((name, value) -> exchange.getResponseHeaders().set(name, value));
      exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
      if (body.length > 0) {
        exchange.getResponseBody().write(body);
      }
    }
  }

  /** The address of a path. */
  public String url(String path) {
    return "https://localhost:" + server.getAddress().getPort() + path;
  }

  /** What was received so far. */
  public List<Call> calls() {
    return List.copyOf(calls);
  }

  @Override
  public void close() {
    server.stop(0);
    threads.shutdownNow();
  }

  /** The key store, which a JVM can also use as its list of trusted certificates. */
  public static Path store() {
    return STORE;
  }

  /** The password of the key store. */
  public static String storePassword() {
    return new String(PASSWORD);
  }

  /** The certificate, for the application's list of trusted ones. */
  public static String certificate() {
    try {
      KeyStore keys = KeyStore.getInstance(STORE.toFile(), PASSWORD);
      return "-----BEGIN CERTIFICATE-----\n"
          + Base64.getMimeEncoder().encodeToString(keys.getCertificate("stub").getEncoded())
          + "\n-----END CERTIFICATE-----\n";
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The private key of the certificate, for another server of the tests. */
  static String privateKey() {
    try {
      KeyStore keys = KeyStore.getInstance(STORE.toFile(), PASSWORD);
      return "-----BEGIN PRIVATE KEY-----\n"
          + Base64.getMimeEncoder().encodeToString(keys.getKey("stub", PASSWORD).getEncoded())
          + "\n-----END PRIVATE KEY-----\n";
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Trusts this certificate and no other. */
  static SSLContext trusting() {
    try {
      TrustManagerFactory managers =
          TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      KeyStore trusted = KeyStore.getInstance("PKCS12");
      trusted.load(null, null);
      KeyStore keys = KeyStore.getInstance(STORE.toFile(), PASSWORD);
      trusted.setCertificateEntry("stub", keys.getCertificate("stub"));
      managers.init(trusted);
      SSLContext context = SSLContext.getInstance("TLS");
      context.init(null, managers.getTrustManagers(), null);
      return context;
    } catch (IOException | GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Path createStore() {
    try {
      Path store = Files.createTempDirectory("stub-source").resolve("stub.p12");
      Process keytool =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                  "-genkeypair",
                  "-alias",
                  "stub",
                  "-keyalg",
                  "EC",
                  "-dname",
                  "CN=localhost",
                  "-ext",
                  "SAN=dns:localhost",
                  "-validity",
                  "2",
                  "-storetype",
                  "PKCS12",
                  "-keystore",
                  store.toString(),
                  "-storepass",
                  new String(PASSWORD))
              .redirectErrorStream(true)
              .start();
      String output = new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (keytool.waitFor() != 0) {
        throw new IllegalStateException(output);
      }
      return store;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
