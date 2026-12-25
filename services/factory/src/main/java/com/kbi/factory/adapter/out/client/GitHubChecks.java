package com.kbi.factory.adapter.out.client;

import com.kbi.factory.application.model.result.CheckResult;
import com.kbi.factory.application.model.result.RerunOutcome;
import com.kbi.factory.application.port.out.CiHost;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * The CI checks of GitHub's commits. A check of GitHub Actions is run again as its workflow run's
 * failed jobs; another CI's check only if GitHub lets the factory ask for it.
 */
public final class GitHubChecks implements CiHost {

  private static final String ACTIONS = "actions:";
  private static final String CHECK = "check:";
  private static final Set<String> FAILURES = Set.of("failure", "timed_out");
  private static final Pattern WORKFLOW_RUN = Pattern.compile("/actions/runs/(\\d{1,18})");
  private static final int PAGE = 100;
  private static final int PAGES = 5;

  private final GitHubApi github;

  /** Reads and reruns checks through the API. */
  public GitHubChecks(GitHubApi github) {
    this.github = github;
  }

  @Override
  public List<CheckResult> failed(RepositoryName repository, String commit) {
    List<CheckResult> failed = new ArrayList<>();
    for (int page = 1; page <= PAGES; page++) {
      final int number = page;
      List<Map<?, ?>> runs =
          github.guarded(() ->
              GitHubJson.objects(
                  GitHubJson.required(
                      github
                          .request(
                              repository,
                              HttpMethod.GET,
                              GitHubApi.REPOSITORY
                                  + "/commits/{commit}/check-runs?filter=all&per_page="
                                  + PAGE
                                  + "&page="
                                  + number,
                              commit)
                          .retrieve()
                          .body(GitHubJson.OBJECT)),
                  "check_runs"));
      runs.stream()
          .filter(run -> FAILURES.contains(String.valueOf(run.get("conclusion"))))
          .map(GitHubChecks::result)
          .forEach(failed::add);
      if (runs.size() < PAGE) {
        break;
      }
    }
    return failed;
  }

  @Override
  public RerunOutcome rerun(RepositoryName repository, String rerunKey) {
    boolean actions = rerunKey.startsWith(ACTIONS);
    long id = Long.parseLong(rerunKey.substring((actions ? ACTIONS : CHECK).length()));
    String path =
        GitHubApi.REPOSITORY
            + (actions
                ? "/actions/runs/" + id + "/rerun-failed-jobs"
                : "/check-runs/" + id + "/rerequest");
    return github.guarded(() ->
        github
            .request(repository, HttpMethod.POST, path)
            .exchange((sent, response) -> outcome(actions, response.getStatusCode())));
  }

  private static RerunOutcome outcome(boolean actions, HttpStatusCode status) {
    if (status.is2xxSuccessful()) {
      return RerunOutcome.ASKED;
    }
    if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
      return RerunOutcome.NOT_POSSIBLE;
    }
    if (status.isSameCodeAs(HttpStatus.FORBIDDEN)
        || status.isSameCodeAs(HttpStatus.CONFLICT)
        || status.isSameCodeAs(HttpStatus.UNPROCESSABLE_CONTENT)) {
      // A workflow that still runs refuses for now; another App's check refuses for good.
      return actions ? RerunOutcome.LATER : RerunOutcome.NOT_POSSIBLE;
    }
    throw new IllegalStateException("GitHub answered " + status);
  }

  private static CheckResult result(Map<?, ?> run) {
    if (!(run.get("id") instanceof Number id)) {
      throw new IllegalStateException("GitHub named no check run");
    }
    String name = GitHubJson.text(run, "name");
    String url = String.valueOf(run.get("details_url"));
    Matcher workflow = WORKFLOW_RUN.matcher(url);
    boolean actions =
        run.get("app") instanceof Map<?, ?> app
            && "github-actions".equals(app.get("slug"))
            && workflow.find();
    return new CheckResult(
        name.substring(0, Math.min(name.length(), CheckFailure.CHECK_LENGTH)),
        Long.toString(id.longValue()),
        GitHubJson.text(run, "html_url"),
        actions ? ACTIONS + workflow.group(1) : CHECK + id.longValue());
  }
}
