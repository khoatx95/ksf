package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.PullRequestCommand;
import com.kbi.factory.application.model.result.RemotePullRequest;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.Optional;

/** The pull requests of the Git host, with the same credentials as {@link GitHost}. */
public interface PullRequestHost {

  /** The pull request of the branch into {@code main}, open or closed. */
  Optional<RemotePullRequest> pullRequest(RepositoryName repository, String branch);

  /** The pull request with this number. */
  Optional<RemotePullRequest> pullRequest(RepositoryName repository, int number);

  /** Writes a comment on the pull request, for the team. */
  void comment(RepositoryName repository, int number, String text);

  /** Opens a pull request, or returns the one the branch already has. */
  RemotePullRequest openPullRequest(RepositoryName repository, PullRequestCommand request);

  /** Sets the title and text of the pull request. */
  void describePullRequest(RepositoryName repository, int number, PullRequestCommand request);
}
