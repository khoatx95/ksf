package com.kbi.factory.adapter.out.client;

import com.kbi.factory.application.model.command.CommitCommand;
import com.kbi.factory.application.model.result.RemoteTree;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.SourceFile;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;

/** The Git database of GitHub's repositories. */
public final class GitHubHost implements GitHost {

  private static final String REPOSITORY = GitHubApi.REPOSITORY;

  /** Larger files of a repository are not kept, nor changed. */
  private static final int MAX_TEXT_BYTES = 1024 * 1024;

  /** Few enough that GitHub does not take them for abuse. */
  private static final int PARALLEL_READS = 8;

  private final GitHubApi github;

  /** Reads and writes repositories through the API. */
  public GitHubHost(GitHubApi github) {
    this.github = github;
  }

  @Override
  public Optional<String> branchHead(RepositoryName repository, String branch) {
    // The branch is one of the factory's own names or main, so it needs no encoding.
    return github.guarded(() ->
        github
            .request(repository, HttpMethod.GET, REPOSITORY + "/git/ref/heads/" + branch)
            .exchange((request, response) -> {
              HttpStatusCode status = response.getStatusCode();
              // 409: a repository without any commit.
              if (status.isSameCodeAs(HttpStatus.NOT_FOUND)
                  || status.isSameCodeAs(HttpStatus.CONFLICT)) {
                return Optional.<String>empty();
              }
              GitHubJson.requireSuccess(status);
              return Optional.of(
                  GitHubJson.text(
                      GitHubJson.object(
                          GitHubJson.required(response.bodyTo(GitHubJson.OBJECT)), "object"),
                      "sha"));
            }));
  }

  @Override
  public RemoteTree tree(RepositoryName repository, String commit) {
    return github.guarded(() -> {
      Map<String, Object> found =
          GitHubJson.required(
              github
                  .request(repository, HttpMethod.GET, REPOSITORY + "/git/commits/" + commit)
                  .retrieve()
                  .body(GitHubJson.OBJECT));
      return files(repository, GitHubJson.text(GitHubJson.object(found, "tree"), "sha"));
    });
  }

  @Override
  public Map<String, String> texts(RepositoryName repository, Collection<String> contentIds) {
    Map<String, String> texts = new ConcurrentHashMap<>();
    try (ExecutorService pool =
        Executors.newFixedThreadPool(PARALLEL_READS, Thread.ofVirtual().factory())) {
      List<Future<?>> reads = new ArrayList<>();
      for (String contentId : contentIds) {
        reads.add(
            pool.submit(
                () -> text(repository, contentId).ifPresent(text -> texts.put(contentId, text))));
      }
      for (Future<?> read : reads) {
        read.get();
      }
    } catch (ExecutionException e) {
      throw new IllegalStateException("A file of the repository could not be read", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Reading the repository was interrupted", e);
    }
    return texts;
  }

  private Optional<String> text(RepositoryName repository, String contentId) {
    return github.guarded(() ->
        github
            .request(repository, HttpMethod.GET, REPOSITORY + "/git/blobs/" + contentId)
            .exchange((request, response) -> {
              HttpStatusCode status = response.getStatusCode();
              // A submodule is listed like a file but is no content of this repository.
              if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return Optional.<String>empty();
              }
              GitHubJson.requireSuccess(status);
              return decoded(GitHubJson.required(response.bodyTo(GitHubJson.OBJECT)));
            }));
  }

  /** The text of a blob; empty when it is too large or not UTF-8 text. */
  private static Optional<String> decoded(Map<String, Object> blob) {
    if (!(blob.get("size") instanceof Number size) || size.longValue() > MAX_TEXT_BYTES) {
      return Optional.empty();
    }
    byte[] bytes = Base64.getMimeDecoder().decode(GitHubJson.text(blob, "content"));
    try {
      String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
      return text.indexOf('\0') < 0 ? Optional.of(text) : Optional.empty();
    } catch (CharacterCodingException e) {
      return Optional.empty();
    }
  }

  @Override
  public RemoteTree writeTree(
      RepositoryName repository,
      @Nullable String baseTree,
      List<SourceFile> files,
      List<String> deletions) {
    List<Map<String, Object>> entries = new ArrayList<>();
    for (SourceFile file : files) {
      Map<String, Object> entry = entry(file.path(), file.text().startsWith("#!"));
      entry.put("content", file.text());
      entries.add(entry);
    }
    for (String path : deletions) {
      Map<String, Object> entry = entry(path, false);
      entry.put("sha", null);
      entries.add(entry);
    }
    Map<String, Object> body = new LinkedHashMap<>();
    if (baseTree != null) {
      body.put("base_tree", baseTree);
    }
    body.put("tree", entries);
    return github.guarded(() ->
        files(
            repository,
            GitHubJson.text(github.post(repository, REPOSITORY + "/git/trees", body), "sha")));
  }

  @Override
  public String commit(RepositoryName repository, CommitCommand commit) {
    Map<String, Object> body =
        Map.of("message", commit.message(), "tree", commit.treeId(), "parents", commit.parents());
    return github.guarded(
        () -> GitHubJson.text(github.post(repository, REPOSITORY + "/git/commits", body), "sha"));
  }

  @Override
  public boolean moveBranch(
      RepositoryName repository, String branch, String commit, boolean create) {
    Map<String, Object> body =
        create
            ? Map.of("ref", "refs/heads/" + branch, "sha", commit)
            : Map.of("sha", commit, "force", false);
    String path = create ? REPOSITORY + "/git/refs" : REPOSITORY + "/git/refs/heads/" + branch;
    return github.guarded(() ->
        github
            .request(repository, create ? HttpMethod.POST : HttpMethod.PATCH, path)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange((request, response) -> {
              HttpStatusCode status = response.getStatusCode();
              // 422: the branch exists, or the commit does not follow its head.
              if (status.isSameCodeAs(HttpStatus.UNPROCESSABLE_CONTENT)) {
                return false;
              }
              GitHubJson.requireSuccess(status);
              return true;
            }));
  }

  private RemoteTree files(RepositoryName repository, String treeId) {
    Map<String, Object> found =
        GitHubJson.required(
            github
                .request(
                    repository,
                    HttpMethod.GET,
                    REPOSITORY + "/git/trees/" + treeId + "?recursive=1")
                .retrieve()
                .body(GitHubJson.OBJECT));
    // A repository too large to list in one answer is refused rather than compared in part.
    if (!Boolean.FALSE.equals(found.get("truncated"))) {
      throw new IllegalStateException("The repository has more files than GitHub lists at once");
    }
    Map<String, String> files = new LinkedHashMap<>();
    for (Map<?, ?> entry : GitHubJson.objects(found, "tree")) {
      if (!"tree".equals(entry.get("type"))) {
        files.put(GitHubJson.text(entry, "path"), GitHubJson.text(entry, "sha"));
      }
    }
    return new RemoteTree(treeId, files);
  }

  private static Map<String, Object> entry(String path, boolean executable) {
    Map<String, Object> entry = new LinkedHashMap<>();
    entry.put("path", path);
    entry.put("mode", executable ? "100755" : "100644");
    entry.put("type", "blob");
    return entry;
  }
}
