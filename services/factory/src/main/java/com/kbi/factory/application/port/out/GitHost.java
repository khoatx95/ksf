package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.CommitCommand;
import com.kbi.factory.application.model.result.RemoteTree;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.SourceFile;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The Git host that holds the projects' repositories. Every call on a repository uses a credential
 * that is good for that repository only (PRD-012 FR-006). A call fails when the host cannot be
 * reached or refuses.
 */
public interface GitHost {

  /** The commit the branch is at; empty when the repository has no such branch. */
  Optional<String> branchHead(RepositoryName repository, String branch);

  /** The files of the commit. */
  RemoteTree tree(RepositoryName repository, String commit);

  /**
   * The texts of these contents, by their ID. One that is no text file of a size the factory keeps
   * is left out.
   */
  Map<String, String> texts(RepositoryName repository, Collection<String> contentIds);

  /**
   * Makes a tree of the files of {@code baseTree}, or of no files without one, with these written
   * and these removed. No commit holds it yet, so it changes nothing that people see.
   */
  RemoteTree writeTree(
      RepositoryName repository,
      @Nullable String baseTree,
      List<SourceFile> files,
      List<String> deletions);

  /** Makes a commit that no branch holds yet, and returns it. */
  String commit(RepositoryName repository, CommitCommand commit);

  /**
   * Creates the branch at the commit, or moves it forward to it. False, and nothing moved, when the
   * branch exists already or the commit does not follow its head: a history is never rewritten.
   */
  boolean moveBranch(RepositoryName repository, String branch, String commit, boolean create);
}
