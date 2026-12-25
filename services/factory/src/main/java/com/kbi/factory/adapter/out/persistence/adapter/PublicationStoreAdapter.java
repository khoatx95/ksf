package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.PublishedBranch;
import com.kbi.factory.adapter.out.persistence.entity.PublishedOutcome;
import com.kbi.factory.adapter.out.persistence.entity.RunPublicationEntity;
import com.kbi.factory.adapter.out.persistence.repository.RunPublicationRepository;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.PublicationState;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;
import org.springframework.transaction.support.TransactionOperations;

/** Publications in PostgreSQL. Only the step that holds a run's job writes one. */
public final class PublicationStoreAdapter implements PublicationStore {

  /** Who writes: the pipeline, not a person. */
  private static final String ACTOR = "system:orchestrator";

  private final RunPublicationRepository publications;
  private final TransactionOperations transactions;

  /** Reads and writes through the repository. */
  public PublicationStoreAdapter(
      RunPublicationRepository publications, TransactionOperations transactions) {
    this.publications = publications;
    this.transactions = transactions;
  }

  @Override
  public Optional<Publication> find(ProjectId projectId, RunId runId) {
    return publications
        .findByRunIdAndProjectId(runId.value(), projectId.value())
        .map(PublicationStoreAdapter::toDomain);
  }

  @Override
  public void save(Publication publication) {
    Publication.Commits commits = publication.commits();
    Publication.PullRequest pull = publication.pullRequest();
    RunPublicationEntity row =
        new RunPublicationEntity(
            publication.runId().value(),
            publication.projectId().value(),
            new PublishedBranch(
                publication.repository().full(),
                publication.branch(),
                commits.codeVersion(),
                commits.confirmed(),
                commits.pending(),
                commits.base()),
            new PublishedOutcome(
                publication.state().name(),
                pull == null ? null : pull.number(),
                pull == null ? null : pull.url(),
                publication.problem()),
            publication.updatedAt(),
            ACTOR);
    transactions.executeWithoutResult(status -> publications.save(row));
  }

  static Publication toDomain(RunPublicationEntity row) {
    PublishedBranch branch = row.getBranch();
    PublishedOutcome outcome = row.getOutcome();
    Integer number = outcome.pullNumber();
    String url = outcome.pullUrl();
    return new Publication(
        new RunId(row.getRunId()),
        new ProjectId(row.getProjectId()),
        RepositoryName.parse(branch.repository()),
        branch.branchName(),
        PublicationState.valueOf(outcome.publicationState()),
        new Publication.Commits(
            branch.codeVersionNumber(),
            branch.confirmedCommit(),
            branch.pendingCommit(),
            branch.baseCommit()),
        number == null || url == null ? null : new Publication.PullRequest(number, url),
        outcome.problem(),
        row.getUnreviewedCommit(),
        row.getUpdatedAt());
  }
}
