package com.kbi.factory.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/**
 * The parts of GitHub's REST API that the factory calls: an App's installation tokens, each good
 * for the repositories it was asked for only, the Git database, pull requests and check runs. No
 * request leaves the machine, and no account or credential of GitHub is used.
 */
public final class GitHubStandIn {

  private static final GitHubStandIn SHARED = new GitHubStandIn();
  private static final Pattern REPOSITORY = Pattern.compile("/repos/([^/]+/[^/]+)(/.*)");
  private static final Pattern TOKEN = Pattern.compile("/app/installations/([0-9]+)/access_tokens");

  private final JsonMapper json = JsonMapper.builder().build();
  private final KeyPair app = generated();
  private final HttpServer server;
  private final Map<String, Repository> repositories = new ConcurrentHashMap<>();
  private final Map<String, List<String>> tokens = new ConcurrentHashMap<>();
  private final List<Map<String, Object>> tokenRequests = new CopyOnWriteArrayList<>();
  private final AtomicInteger refusedPulls = new AtomicInteger();
  private final AtomicInteger lostAnswers = new AtomicInteger();
  private final AtomicInteger checkIds = new AtomicInteger(1000);

  /** A commit: its tree, what it follows and its message. */
  private record Commit(String tree, List<String> parents, String message) {}

  /** A file of a tree. */
  private record Entry(String blob, String mode) {}

  /**
   * A pull request of a branch.
   *
   * @param ended the commit it had when it was merged or closed; empty while it is open
   */
  public record Pull(
      int number,
      String head,
      String title,
      String body,
      boolean open,
      boolean merged,
      String ended) {}

  /** A check run of a commit. */
  private record Check(long id, String name, String app) {}

  private static final class Repository {
    final Map<String, String> blobs = new ConcurrentHashMap<>();
    final Map<String, Map<String, Entry>> trees = new ConcurrentHashMap<>();
    final Map<String, Commit> commits = new ConcurrentHashMap<>();
    final Map<String, String> branches = new ConcurrentHashMap<>();
    final List<Pull> pulls = new CopyOnWriteArrayList<>();
    final Map<String, List<Check>> failedChecks = new ConcurrentHashMap<>();
    final List<String> comments = new CopyOnWriteArrayList<>();
    final List<String> reruns = new CopyOnWriteArrayList<>();
  }

  private record Answer(int status, Object body) {}

  private GitHubStandIn() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    server.createContext("/", this::handle);
    server.start();
  }

  /** The server shared by the tests of one JVM. */
  public static GitHubStandIn shared() {
    return SHARED;
  }

  /** Where its API is. */
  public String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  /** The private key of the App, in PEM. */
  public String privateKey() {
    return "-----BEGIN PRIVATE KEY-----\n"
        + Base64.getMimeEncoder().encodeToString(app.getPrivate().getEncoded())
        + "\n-----END PRIVATE KEY-----\n";
  }

  /** Creates the repository with these files on {@code main}. */
  public synchronized void create(String name, Map<String, String> files) {
    Repository repository = new Repository();
    repositories.put(name, repository);
    repository.branches.put(
        "main", commit(repository, write(repository, Map.of(), files), List.of(), "Initial"));
  }

  /** Commits the file on the branch as a person would, creating the branch from main if needed. */
  public synchronized String push(String name, String branch, String path, String text) {
    Repository repository = repository(name);
    String head = some(repository.branches.getOrDefault(branch, repository.branches.get("main")));
    String tree =
        write(repository, some(repository.trees.get(tree(repository, head))), Map.of(path, text));
    String commit = commit(repository, tree, List.of(head), "By hand");
    repository.branches.put(branch, commit);
    return commit;
  }

  /** Deletes the branch. */
  public void delete(String name, String branch) {
    repository(name).branches.remove(branch);
  }

  /** The commit the branch is at. */
  public Optional<String> head(String name, String branch) {
    return Optional.ofNullable(repository(name).branches.get(branch));
  }

  /** The commits that a commit follows. */
  public List<String> parents(String name, String commit) {
    return some(repository(name).commits.get(commit)).parents();
  }

  /** The text of every file at the branch's head, by path. */
  public Map<String, String> files(String name, String branch) {
    Repository repository = repository(name);
    Map<String, String> files = new TreeMap<>();
    some(repository.trees.get(tree(repository, some(repository.branches.get(branch)))))
        .forEach((path, entry) -> files.put(path, repository.blobs.get(entry.blob())));
    return files;
  }

  /** The Git mode of the file at the branch's head. */
  public String mode(String name, String branch, String path) {
    Repository repository = repository(name);
    return some(some(repository.trees.get(tree(repository, some(repository.branches.get(branch)))))
            .get(path))
        .mode();
  }

  /** The pull requests of the repository. */
  public List<Pull> pulls(String name) {
    return List.copyOf(repository(name).pulls);
  }

  /** Merges or closes the pull request, as a person would; a merge moves {@code main}. */
  public synchronized void end(String name, int number, boolean merged) {
    Repository repository = repository(name);
    Pull pull = repository.pulls.get(number - 1);
    if (merged) {
      repository.branches.put("main", some(repository.branches.get(pull.head())));
    }
    repository.pulls.set(
        number - 1,
        new Pull(
            number,
            pull.head(),
            pull.title(),
            pull.body(),
            false,
            merged,
            some(repository.branches.get(pull.head()))));
  }

  /**
   * Has a check of the commit fail, run by {@code github-actions} in workflow run 77 or by another
   * App.
   */
  public void failCheck(String name, String commit, String check, String app) {
    repository(name)
        .failedChecks
        .computeIfAbsent(commit, unused -> new CopyOnWriteArrayList<>())
        .add(new Check(checkIds.incrementAndGet(), check, app));
  }

  /** The paths that were asked to run again, such as {@code /actions/runs/77/rerun-failed-jobs}. */
  public List<String> reruns(String name) {
    return List.copyOf(repository(name).reruns);
  }

  /** The comments written on the repository's pull requests. */
  public List<String> comments(String name) {
    return List.copyOf(repository(name).comments);
  }

  /** The bodies of the requests for installation tokens. */
  public List<Map<String, Object>> tokenRequests() {
    return List.copyOf(tokenRequests);
  }

  /** A token that is good for these repositories. */
  public String tokenFor(String name) {
    return tokens.entrySet().stream()
        .filter(token -> token.getValue().equals(List.of(name)))
        .map(Map.Entry::getKey)
        .findFirst()
        .orElseThrow();
  }

  /** The next pull requests to be opened are refused with a server error. */
  public void refusePulls(int count) {
    refusedPulls.set(count);
  }

  /** The next pull request is opened, and the answer is lost, as when the caller dies. */
  public void loseNextPullAnswer() {
    lostAnswers.set(1);
  }

  private void handle(HttpExchange exchange) throws IOException {
    Answer answer;
    try {
      answer = answer(exchange);
    } catch (RuntimeException e) {
      answer = new Answer(500, Map.of("message", String.valueOf(e)));
    }
    byte[] body = json.writeValueAsBytes(answer.body());
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(answer.status(), body.length);
    exchange.getResponseBody().write(body);
    exchange.close();
  }

  @SuppressWarnings("unchecked")
  private synchronized Answer answer(HttpExchange exchange) throws IOException {
    final String method = exchange.getRequestMethod();
    String path = exchange.getRequestURI().getPath();
    String authorization = exchange.getRequestHeaders().getFirst("Authorization");
    String bearer = authorization == null ? "" : authorization.replace("Bearer ", "");
    byte[] sent = exchange.getRequestBody().readAllBytes();
    Map<String, Object> body = sent.length == 0 ? Map.of() : json.readValue(sent, Map.class);

    Matcher grant = TOKEN.matcher(path);
    if (grant.matches()) {
      return signedByTheApp(bearer) ? token(Integer.parseInt(grant.group(1)), body) : refused();
    }
    Matcher matcher = REPOSITORY.matcher(path);
    if (!matcher.matches() || !repositories.containsKey(matcher.group(1))) {
      return notFound();
    }
    String name = matcher.group(1);
    String rest = matcher.group(2);
    if ("/installation".equals(rest)) {
      return signedByTheApp(bearer) ? new Answer(200, Map.of("id", installation(name))) : refused();
    }
    // GitHub does not tell a token of another repository that this one exists.
    if (!tokens.getOrDefault(bearer, List.of()).contains(name)) {
      return notFound();
    }
    return api(repository(name), method, rest, exchange.getRequestURI().getRawQuery(), body);
  }

  private Answer token(int installation, Map<String, Object> body) {
    String name =
        repositories.keySet().stream()
            .filter(found -> installation(found) == installation)
            .findFirst()
            .orElseThrow();
    tokenRequests.add(body);
    String token = "ghs-" + UUID.randomUUID();
    String owner = name.substring(0, name.indexOf('/'));
    tokens.put(
        token,
        ((List<?>) some(body.get("repositories")))
            .stream().map(repo -> owner + "/" + repo).toList());
    return new Answer(201, Map.of("token", token));
  }

  @SuppressWarnings("unchecked")
  private Answer api(
      Repository repository, String method, String path, String query, Map<String, Object> body) {
    if (path.startsWith("/commits/") && path.endsWith("/check-runs")) {
      return checks(repository, path.substring("/commits/".length(), path.lastIndexOf('/')));
    }
    if (path.startsWith("/issues/") && path.endsWith("/comments")) {
      repository.comments.add(text(body, "body"));
      return new Answer(201, Map.of("id", repository.comments.size()));
    }
    if (path.startsWith("/actions/runs/") || path.startsWith("/check-runs/")) {
      repository.reruns.add(path);
      // Only the App that made a check run may ask for it again.
      return path.startsWith("/actions/")
          ? new Answer(201, Map.of())
          : new Answer(403, Map.of("message", "Resource not accessible by integration"));
    }
    if (path.startsWith("/git/ref/heads/")) {
      String head = repository.branches.get(path.substring("/git/ref/heads/".length()));
      return head == null ? notFound() : new Answer(200, Map.of("object", Map.of("sha", head)));
    }
    if (path.startsWith("/git/commits/")) {
      return new Answer(
          200,
          Map.of(
              "tree", Map.of("sha", tree(repository, path.substring("/git/commits/".length())))));
    }
    if (path.startsWith("/git/blobs/")) {
      String text = repository.blobs.get(path.substring("/git/blobs/".length()));
      if (text == null) {
        return notFound();
      }
      byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
      return new Answer(
          200,
          Map.of("size", bytes.length, "content", Base64.getMimeEncoder().encodeToString(bytes)));
    }
    if (path.startsWith("/git/trees/")) {
      return listed(repository, path.substring("/git/trees/".length()));
    }
    if ("/git/trees".equals(path)) {
      return new Answer(201, Map.of("sha", written(repository, body)));
    }
    if ("/git/commits".equals(path)) {
      String commit =
          commit(
              repository,
              text(body, "tree"),
              (List<String>) some(body.get("parents")),
              text(body, "message"));
      return new Answer(201, Map.of("sha", commit));
    }
    if ("/git/refs".equals(path)) {
      String branch = text(body, "ref").substring("refs/heads/".length());
      return repository.branches.putIfAbsent(branch, text(body, "sha")) == null
          ? new Answer(201, Map.of())
          : unprocessable();
    }
    if (path.startsWith("/git/refs/heads/") && "PATCH".equals(method)) {
      return forward(
          repository,
          path.substring("/git/refs/heads/".length()),
          text(body, "sha"),
          Boolean.TRUE.equals(body.get("force")));
    }
    if ("/pulls".equals(path) && "GET".equals(method)) {
      return found(repository, query);
    }
    if ("/pulls".equals(path)) {
      return opened(repository, body);
    }
    if (path.startsWith("/pulls/")) {
      int number = Integer.parseInt(path.substring("/pulls/".length()));
      Pull pull = repository.pulls.get(number - 1);
      if ("GET".equals(method)) {
        return new Answer(200, described(repository, pull));
      }
      repository.pulls.set(
          number - 1,
          new Pull(
              number,
              pull.head(),
              text(body, "title"),
              text(body, "body"),
              pull.open(),
              pull.merged(),
              pull.ended()));
      return new Answer(200, Map.of());
    }
    return notFound();
  }

  private static Answer checks(Repository repository, String commit) {
    List<Map<String, Object>> runs =
        repository.failedChecks.getOrDefault(commit, List.of()).stream()
            .map(check ->
                Map.of(
                    "id",
                    check.id(),
                    "name",
                    check.name(),
                    "conclusion",
                    "failure",
                    "details_url",
                    "https://github.test/actions/runs/77/job/" + check.id(),
                    "html_url",
                    "https://github.test/runs/" + check.id(),
                    "app",
                    Map.of("slug", check.app())))
            .toList();
    return new Answer(200, Map.of("total_count", runs.size(), "check_runs", runs));
  }

  private Answer listed(Repository repository, String tree) {
    List<Map<String, Object>> entries = new ArrayList<>();
    some(repository.trees.get(tree))
        .forEach((path, entry) ->
            entries.add(
                Map.of("path", path, "type", "blob", "sha", entry.blob(), "mode", entry.mode())));
    return new Answer(200, Map.of("truncated", false, "tree", entries));
  }

  private String written(Repository repository, Map<String, Object> body) {
    Map<String, Entry> files = new TreeMap<>();
    if (body.get("base_tree") instanceof String base) {
      files.putAll(some(repository.trees.get(base)));
    }
    for (Object item : (List<?>) some(body.get("tree"))) {
      Map<?, ?> entry = (Map<?, ?>) item;
      String path = (String) entry.get("path");
      if (entry.get("content") instanceof String content) {
        files.put(path, new Entry(blob(repository, content), (String) some(entry.get("mode"))));
      } else if (files.remove(path) == null) {
        throw new IllegalStateException("Removes a file the tree has not: " + path);
      }
    }
    return tree(repository, files);
  }

  private Answer forward(Repository repository, String branch, String commit, boolean force) {
    String head = repository.branches.get(branch);
    if (head == null || (!force && !follows(repository, commit, head))) {
      return unprocessable();
    }
    repository.branches.put(branch, commit);
    return new Answer(200, Map.of());
  }

  private static boolean follows(Repository repository, String commit, String ancestor) {
    return commit.equals(ancestor)
        || some(repository.commits.get(commit)).parents().stream()
            .anyMatch(parent -> follows(repository, parent, ancestor));
  }

  private Answer found(Repository repository, String query) {
    Map<String, String> parameters = new LinkedHashMap<>();
    for (String pair : query.split("&", -1)) {
      String[] parts = pair.split("=", 2);
      parameters.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
    }
    String head = some(parameters.get("head"));
    String branch = head.substring(head.indexOf(':') + 1);
    return new Answer(
        200,
        repository.pulls.stream()
            .filter(pull -> pull.head().equals(branch))
            .map(pull -> described(repository, pull))
            .toList());
  }

  private Answer opened(Repository repository, Map<String, Object> body) {
    if (refusedPulls.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
      return new Answer(502, Map.of("message", "Server error"));
    }
    String head = text(body, "head");
    if (repository.pulls.stream().anyMatch(pull -> pull.head().equals(head) && pull.open())) {
      return unprocessable();
    }
    Pull pull =
        new Pull(
            repository.pulls.size() + 1,
            head,
            text(body, "title"),
            text(body, "body"),
            true,
            false,
            "");
    repository.pulls.add(pull);
    return lostAnswers.getAndSet(0) > 0
        ? new Answer(502, Map.of("message", "Server error"))
        : new Answer(201, described(repository, pull));
  }

  private static Map<String, Object> described(Repository repository, Pull pull) {
    String head = pull.open() ? repository.branches.getOrDefault(pull.head(), "") : pull.ended();
    Map<String, Object> described = new LinkedHashMap<>();
    described.put("number", pull.number());
    described.put("html_url", "https://github.test/pull/" + pull.number());
    described.put("state", pull.open() ? "open" : "closed");
    described.put("merged_at", pull.merged() ? "2026-12-25T10:00:00Z" : null);
    described.put("head", Map.of("sha", head));
    return described;
  }

  private Repository repository(String name) {
    return some(repositories.get(name));
  }

  private static <T> T some(@Nullable T value) {
    return Objects.requireNonNull(value);
  }

  private static String text(Map<String, Object> body, String field) {
    return (String) some(body.get(field));
  }

  private static int installation(String name) {
    return Math.floorMod(name.hashCode(), 1_000_000) + 1;
  }

  private static String tree(Repository repository, String commit) {
    return some(repository.commits.get(commit)).tree();
  }

  private String tree(Repository repository, Map<String, Entry> entries) {
    String id = id("tree" + entries);
    repository.trees.put(id, entries);
    return id;
  }

  private String write(Repository repository, Map<String, ?> base, Map<String, String> files) {
    Map<String, Entry> entries = new TreeMap<>();
    base.forEach((path, entry) -> entries.put(path, (Entry) entry));
    files.forEach((path, text) -> entries.put(path, new Entry(blob(repository, text), "100644")));
    return tree(repository, entries);
  }

  private static String blob(Repository repository, String text) {
    String id = id("blob" + text);
    repository.blobs.put(id, text);
    return id;
  }

  private static String commit(
      Repository repository, String tree, List<String> parents, String message) {
    String id = id("commit" + tree + parents + message + UUID.randomUUID());
    repository.commits.put(id, new Commit(tree, List.copyOf(parents), message));
    return id;
  }

  private static String id(String content) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)))
          .substring(0, 40);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private boolean signedByTheApp(String token) {
    String[] parts = token.split("\\.", -1);
    if (parts.length != 3) {
      return false;
    }
    try {
      Signature signature = Signature.getInstance("SHA256withRSA");
      signature.initVerify(app.getPublic());
      signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
      return signature.verify(Base64.getUrlDecoder().decode(parts[2]));
    } catch (GeneralSecurityException e) {
      return false;
    }
  }

  private static KeyPair generated() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      return generator.generateKeyPair();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Answer notFound() {
    return new Answer(404, Map.of("message", "Not Found"));
  }

  private static Answer refused() {
    return new Answer(401, Map.of("message", "Bad credentials"));
  }

  private static Answer unprocessable() {
    return new Answer(422, Map.of("message", "Unprocessable"));
  }
}
