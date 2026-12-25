package com.kbi.factory.adapter.out.client;

import com.kbi.factory.application.model.command.PullRequestCommand;
import com.kbi.factory.application.model.result.RemotePullRequest;
import com.kbi.factory.application.port.out.PullRequestHost;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;

/** The pull requests of GitHub's repositories. */
public final class GitHubPullRequests implements PullRequestHost {

  private static final String PULLS = GitHubApi.REPOSITORY + "/pulls";

  private final GitHubApi github;

  /** Reads and writes pull requests through the API. */
  public GitHubPullRequests(GitHubApi github) {
    this.github = github;
  }

  @Override
  public Optional<RemotePullRequest> pullRequest(RepositoryName repository, String branch) {
    return github.guarded(() ->
        GitHubJson.required(
                github
                    .request(
                        repository,
                        HttpMethod.GET,
                        PULLS + "?head={head}&base=main&state=all",
                        repository.owner() + ":" + branch)
                    .retrieve()
                    .body(GitHubJson.OBJECTS))
            .stream()
            .findFirst()
            .map(GitHubPullRequests::pull));
  }

  @Override
  public Optional<RemotePullRequest> pullRequest(RepositoryName repository, int number) {
    return github.guarded(() ->
        github
            .request(repository, HttpMethod.GET, PULLS + "/" + number)
            .exchange((sent, response) -> {
              HttpStatusCode status = response.getStatusCode();
              if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return Optional.<RemotePullRequest>empty();
              }
              GitHubJson.requireSuccess(status);
              return Optional.of(pull(GitHubJson.required(response.bodyTo(GitHubJson.OBJECT))));
            }));
  }

  @Override
  public void comment(RepositoryName repository, int number, String text) {
    github.guarded(() ->
        github.post(
            repository,
            GitHubApi.REPOSITORY + "/issues/" + number + "/comments",
            Map.of("body", text)));
  }

  @Override
  public RemotePullRequest openPullRequest(RepositoryName repository, PullRequestCommand request) {
    Map<String, Object> body =
        Map.of(
            "title",
            request.title(),
            "head",
            request.head(),
            "base",
            "main",
            "body",
            request.body());
    Optional<RemotePullRequest> opened =
        github.guarded(() ->
            github
                .request(repository, HttpMethod.POST, PULLS)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange((sent, response) -> {
                  HttpStatusCode status = response.getStatusCode();
                  // 422: the branch has a pull request already, or nothing to merge.
                  if (status.isSameCodeAs(HttpStatus.UNPROCESSABLE_CONTENT)) {
                    return Optional.<RemotePullRequest>empty();
                  }
                  GitHubJson.requireSuccess(status);
                  return Optional.of(pull(GitHubJson.required(response.bodyTo(GitHubJson.OBJECT))));
                }));
    return opened
        .or(() -> pullRequest(repository, request.head()))
        .orElseThrow(() -> new IllegalStateException("GitHub refused the pull request"));
  }

  @Override
  public void describePullRequest(
      RepositoryName repository, int number, PullRequestCommand request) {
    Map<String, Object> body = Map.of("title", request.title(), "body", request.body());
    github.guarded(() ->
        github
            .request(repository, HttpMethod.PATCH, PULLS + "/" + number)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .toBodilessEntity());
  }

  private static RemotePullRequest pull(Map<String, Object> found) {
    if (!(found.get("number") instanceof Integer number)) {
      throw new IllegalStateException("GitHub named no pull request number");
    }
    return new RemotePullRequest(
        number,
        GitHubJson.text(found, "html_url"),
        "open".equals(found.get("state")),
        found.get("merged_at") != null,
        GitHubJson.text(GitHubJson.object(found, "head"), "sha"));
  }
}
