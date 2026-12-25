package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.CommitCommand;
import com.kbi.factory.application.model.command.PullRequestCommand;
import com.kbi.factory.application.model.result.RemotePullRequest;
import com.kbi.factory.application.model.result.RemoteTree;
import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.PublishPorts;
import com.kbi.factory.application.service.ports.PublishSettings;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.MainComparison;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.PublicationState;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.SourceFile;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Publishes what was approved as one pull request (PRD-012). The branch of the run only ever moves
 * forward, and only from a commit the factory made itself. Every part can run again after a crash:
 * a commit is recorded before the branch gets it, and the pull request is looked up before one is
 * opened.
 */
public final class PublishStep implements DeliveryWork {

  private static final String MAIN = "main";

  private final PublishPorts ports;
  private final BuildPorts builds;
  private final PublishSettings settings;
  private final CodeDigests digests;
  private final Clock clock;

  /** Wires the step to its ports. */
  public PublishStep(PublishPorts ports, BuildPorts builds, PublishSettings settings, Clock clock) {
    this.ports = ports;
    this.builds = builds;
    this.settings = settings;
    this.digests = new CodeDigests(ports.digester());
    this.clock = clock;
  }

  @Override
  public StepOutcome deliver(Run run) {
    Optional<RepositoryName> configured =
        ports.projects().find(run.projectId()).flatMap(found -> settings.repository(found.name()));
    if (configured.isEmpty()) {
      return StepOutcome.blocked("No repository is set for this project; ask the operator.");
    }
    RepositoryName repository = configured.get();
    Approved approved = approved(run);
    Publication before =
        ports
            .publications()
            .find(run.projectId(), run.id())
            .filter(found -> found.repository().equals(repository))
            .orElseGet(() -> Publication.none(run, repository, clock.instant()));
    String head = ports.git().branchHead(repository, before.branch()).orElse(null);
    if (head != null && !before.wrote(head)) {
      return edited(before);
    }
    if (head != null && before.holds(approved.codeVersion(), head)) {
      return open(approved, before.confirmed(clock.instant()));
    }
    return push(approved, before, head);
  }

  private StepOutcome push(Approved approved, Publication before, @Nullable String head) {
    RepositoryName repository = before.repository();
    Optional<String> main = ports.git().branchHead(repository, MAIN);
    if (main.isEmpty()) {
      return blocked(before, "The repository has no branch main; create one, then resume.");
    }
    RemoteTree there = ports.git().tree(repository, main.get());
    Optional<MainSnapshot> seen =
        ports.main().latest(approved.run().projectId(), approved.run().id());
    if (seen.filter(known -> known.designChanged(there.files())).isPresent()) {
      // This comes before the return to the agent for the order of migrations (PRD-014 FR-003).
      ports
          .publications()
          .save(before.stopped(PublicationState.BLOCKED, MainReturns.CHANGED, clock.instant()));
      return StepOutcome.mainChanged(MainReturns.CHANGED);
    }
    MainComparison comparison =
        MainComparison.of(
            there.files(), ids(repository, approved.base()), ids(repository, approved.files()));
    if (!comparison.conflicts().isEmpty()) {
      return conflicted(before, String.join("; ", comparison.conflicts()));
    }
    RemoteTree tree =
        ports.git().writeTree(repository, there.treeId(), approved.files(), comparison.deletions());
    String commit =
        ports
            .git()
            .commit(
                repository,
                new CommitCommand(
                    tree.treeId(),
                    parents(before, head, main.get()),
                    approved.title() + "\n\n" + approved.description()));
    Publication pushing =
        before.pushing(approved.codeVersion(), head, commit, main.get(), clock.instant());
    ports.publications().save(pushing);
    if (!ports.git().moveBranch(repository, pushing.branch(), commit, head == null)) {
      return edited(pushing);
    }
    return open(approved, pushing.confirmed(clock.instant()));
  }

  /** A commit on a branch follows its head, and takes {@code main} along when that moved. */
  private static List<String> parents(Publication before, @Nullable String head, String main) {
    if (head == null) {
      return List.of(main);
    }
    return main.equals(before.commits().base()) ? List.of(head) : List.of(head, main);
  }

  private StepOutcome open(Approved approved, Publication held) {
    ports.publications().save(held);
    RepositoryName repository = held.repository();
    PullRequestCommand request =
        new PullRequestCommand(held.branch(), approved.title(), approved.description());
    Optional<RemotePullRequest> existing = ports.pulls().pullRequest(repository, held.branch());
    RemotePullRequest pull =
        existing.orElseGet(() -> ports.pulls().openPullRequest(repository, request));
    if (!pull.open()) {
      return blocked(
          held, "The pull request " + pull.url() + " was closed; reopen it, then resume.");
    }
    if (existing.isPresent()) {
      ports.pulls().describePullRequest(repository, pull.number(), request);
    }
    ports
        .publications()
        .save(
            held.published(
                new Publication.PullRequest(pull.number(), pull.url()), clock.instant()));
    ports.metrics().completed();
    return StepOutcome.passed(settings.awaitsMerge() ? RunEvent.AWAIT_MERGE : RunEvent.COMPLETE);
  }

  private StepOutcome edited(Publication publication) {
    return blocked(
        publication,
        "The branch "
            + publication.branch()
            + " has commits that the factory did not make; remove them or delete the branch,"
            + " then resume.");
  }

  private StepOutcome blocked(Publication publication, String reason) {
    ports
        .publications()
        .save(publication.stopped(PublicationState.BLOCKED, reason, clock.instant()));
    return StepOutcome.blocked(reason);
  }

  private StepOutcome conflicted(Publication publication, String conflicts) {
    String reason = "Publishing found conflicts with main: " + conflicts;
    StepOutcome outcome = StepOutcome.conflicted(reason);
    ports
        .publications()
        .save(publication.stopped(PublicationState.CONFLICTED, reason, clock.instant()));
    ports.metrics().conflicted();
    return outcome;
  }

  /** The IDs the Git host gives these files, by path: the host computes them, not the factory. */
  private Map<String, String> ids(RepositoryName repository, List<SourceFile> files) {
    return ports.git().writeTree(repository, null, files, List.of()).files();
  }

  /** The code and spec as a person approved them; anything else is never published. */
  private Approved approved(Run run) {
    int number = builds.code().currentVersion(run.id());
    CodeVersion version = builds.code().find(run.projectId(), number).orElseThrow();
    if (ports.decisions().approvals(run.id(), number).isEmpty()) {
      throw new IllegalStateException("The code version has no approval");
    }
    Scaffold scaffold = builds.scaffolds().find(run.projectId(), run.id()).orElseThrow();
    ProjectTree tree = ProjectTree.of(scaffold, builds.code().changes(run.id()));
    if (!digests.tree(tree, version.libraries()).equals(version.treeDigest())) {
      throw new IllegalStateException("The code does not match what was approved");
    }
    int spec = ports.submissions().latestSpec(run.id()).orElseThrow();
    String specPath = "docs/spec/spec-" + spec + ".json";
    List<SourceFile> files = new ArrayList<>(tree.built(version.libraries()));
    files.add(
        new SourceFile(
            specPath, ports.submissions().findSpec(run.projectId(), spec).orElseThrow()));
    return new Approved(
        run,
        number,
        files,
        startedFrom(run, scaffold, tree),
        "feat: run " + run.number() + " of the software factory",
        "Code version "
            + number
            + " and "
            + specPath
            + ", as approved.\nRun: "
            + run.id().value()
            + "\nApproved content: "
            + version.treeDigest().value());
  }

  /** The files that {@code main} is compared with for what the run changed. */
  private List<SourceFile> startedFrom(Run run, Scaffold scaffold, ProjectTree tree) {
    List<SourceFile> scaffolded = ProjectTree.of(scaffold, List.of()).built(List.of());
    Optional<MainSnapshot> from = ports.main().atScaffold(run.projectId(), run.id());
    if (from.isEmpty()) {
      return scaffolded;
    }
    List<String> touched = new ArrayList<>(tree.files().keySet());
    builds.code().changes(run.id()).forEach(change -> touched.add(change.path()));
    MainSnapshot latest = ports.main().latest(run.projectId(), run.id()).orElseThrow();
    return MainSnapshot.startedFrom(from.get(), latest, scaffolded, touched);
  }

  /**
   * What is published: the files of the run, those it started from, and the words of the pull
   * request.
   */
  private record Approved(
      Run run,
      int codeVersion,
      List<SourceFile> files,
      List<SourceFile> base,
      String title,
      String description) {}
}
