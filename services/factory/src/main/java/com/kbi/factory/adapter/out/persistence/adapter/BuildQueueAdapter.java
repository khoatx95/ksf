package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.CodeBuildEntity;
import com.kbi.factory.adapter.out.persistence.mapping.BuildMapper;
import com.kbi.factory.adapter.out.persistence.mapping.ReviewMapper;
import com.kbi.factory.adapter.out.persistence.repository.CodeBuildRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeReviewRepository;
import com.kbi.factory.adapter.out.persistence.repository.SandboxRunnerRepository;
import com.kbi.factory.application.port.out.BuildQueue;
import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** The builds in PostgreSQL, as the sandbox runner takes and ends them. */
public final class BuildQueueAdapter implements BuildQueue {

  private static final String ACTOR = "system:sandbox-runner";

  /** How many candidates one claim looks at before it leaves the rest to the next one. */
  private static final Limit CANDIDATES = Limit.of(10);

  private final CodeBuildRepository builds;
  private final CodeReviewRepository reviews;
  private final SandboxRunnerRepository runner;
  private final TransactionOperations transactions;

  /** Takes and ends builds through the repositories. */
  public BuildQueueAdapter(
      CodeBuildRepository builds,
      CodeReviewRepository reviews,
      SandboxRunnerRepository runner,
      TransactionOperations transactions) {
    this.builds = builds;
    this.reviews = reviews;
    this.runner = runner;
    this.transactions = transactions;
  }

  @Override
  public void seen(List<UUID> holding, Instant at) {
    transactions.executeWithoutResult(status -> {
      runner.seen(at, ACTOR);
      if (!holding.isEmpty()) {
        builds.heartbeat(holding, at, ACTOR);
      }
    });
  }

  @Override
  public Optional<CodeBuild> claimNext(Instant now) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          for (CodeBuildEntity candidate : builds.findDue(now, CANDIDATES)) {
            if (builds.claim(candidate.getId(), now, ACTOR) == 1) {
              return find(candidate.getId());
            }
          }
          return Optional.<CodeBuild>empty();
        }));
  }

  @Override
  public Optional<CodeBuild> find(UUID buildId) {
    return builds.findById(buildId).map(BuildMapper::toBuild);
  }

  @Override
  public boolean finish(UUID buildId, BuildResult result, @Nullable CodeReview review, Instant at) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          int ended =
              builds.finish(
                  buildId,
                  result.status().name(),
                  String.join("\n", result.errors()),
                  String.join("\n", result.missingLibraries()),
                  result.log(),
                  at,
                  ACTOR);
          if (ended == 1 && review != null) {
            reviews.save(ReviewMapper.toRow(review, ACTOR));
          }
          return ended == 1;
        }));
  }
}
