package com.kbi.factory.domain.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What the factory published for a run: the branch, the commits it put there and the pull request.
 *
 * @param branch the branch of the run
 * @param commits what was put on the branch
 * @param pullRequest the pull request; null until one exists
 * @param problem why publishing did not go on; null when it did
 * @param unreviewedCommit a commit on the branch that the factory did not make, which the team has
 *     to review; null when there is none. It is noted by itself and no save changes it.
 */
public record Publication(
    RunId runId,
    ProjectId projectId,
    RepositoryName repository,
    String branch,
    PublicationState state,
    Commits commits,
    @Nullable PullRequest pullRequest,
    @Nullable String problem,
    @Nullable String unreviewedCommit,
    Instant updatedAt) {

  /**
   * The commits of the run's branch. A commit is pending from when it is made until the branch is
   * known to hold it, so a crash in between is not taken for the work of a person.
   *
   * @param codeVersion the code version of the latest commit; 0 before the first
   * @param confirmed the commit the branch was last seen to hold
   * @param pending the commit the factory last made
   * @param base the commit of {@code main} that the latest commit was made on
   */
  public record Commits(
      int codeVersion,
      @Nullable String confirmed,
      @Nullable String pending,
      @Nullable String base) {}

  /** A pull request of the Git host. */
  public record PullRequest(int number, String url) {}

  /** Nothing published yet. */
  public static Publication none(Run run, RepositoryName repository, Instant now) {
    String branch =
        "factory/run-" + run.number() + "-" + run.id().value().toString().substring(0, 8);
    return new Publication(
        run.id(),
        run.projectId(),
        repository,
        branch,
        PublicationState.PUBLISHING,
        new Commits(0, null, null, null),
        null,
        null,
        null,
        now);
  }

  /** Whether the factory put this commit on the branch, so that nobody else changed it. */
  public boolean wrote(String commit) {
    return commit.equals(commits.confirmed()) || commit.equals(commits.pending());
  }

  /** Whether the branch with this head already holds the code version. */
  public boolean holds(int codeVersion, String head) {
    return commits.codeVersion() == codeVersion && head.equals(commits.pending());
  }

  /** With a commit made and about to be put on the branch, which now has {@code head}. */
  public Publication pushing(
      int codeVersion, @Nullable String head, String commit, String base, Instant now) {
    return with(
        PublicationState.PUBLISHING, new Commits(codeVersion, head, commit, base), null, now);
  }

  /** With the branch known to hold the latest commit. */
  public Publication confirmed(Instant now) {
    Commits held =
        new Commits(commits.codeVersion(), commits.pending(), commits.pending(), commits.base());
    return with(PublicationState.PUBLISHING, held, null, now);
  }

  /** Complete, with its pull request. */
  public Publication published(PullRequest request, Instant now) {
    return new Publication(
        runId,
        projectId,
        repository,
        branch,
        PublicationState.PUBLISHED,
        commits,
        request,
        null,
        unreviewedCommit,
        now);
  }

  /** Not published, for the reason. */
  public Publication stopped(PublicationState reason, String text, Instant now) {
    return with(reason, commits, text, now);
  }

  private Publication with(
      PublicationState next, Commits held, @Nullable String text, Instant now) {
    return new Publication(
        runId, projectId, repository, branch, next, held, pullRequest, text, unreviewedCommit, now);
  }
}
