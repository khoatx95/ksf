package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.model.result.RemoteTree;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.ProductPorts;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.MainSnapshot.MainFile;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Reapplication;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.Scaffold;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Keeps runs on the latest {@code main} (PRD-014): while a run is designed it takes what is there,
 * scaffolding starts from it, and a run that returns to the agent with its code has that code
 * reapplied onto it. A change of the contract or the migrations on {@code main} after the design
 * pauses the run.
 */
public final class MainReturns implements ProductMain {

  static final String CHANGED =
      "main changed the API contract or the migrations since the design was approved; redo the"
          + " design, or undo the change on main, then resume.";

  private static final String MAIN = "main";

  /** A longer path is no path of a project, and the file is left alone. */
  private static final int MAX_PATH = 300;

  private final ProductPorts ports;
  private final Function<ProjectName, Optional<RepositoryName>> repositories;
  private final AuditTrail audit;
  private final CodeDigests digests;

  /** Takes {@code main} from the repository that {@code repositories} names for a project. */
  public MainReturns(
      ProductPorts ports,
      Function<ProjectName, Optional<RepositoryName>> repositories,
      AuditPorts auditPorts) {
    this.ports = ports;
    this.repositories = repositories;
    this.audit = new AuditTrail(auditPorts);
    this.digests = new CodeDigests(ports.digester());
  }

  @Override
  public Optional<String> prepare(Run run) {
    Optional<RepositoryName> repository = repository(run);
    if (repository.isEmpty()) {
      return Optional.empty();
    }
    Optional<MainSnapshot> seen = ports.main().latest(run.projectId(), run.id());
    Optional<Scaffold> scaffold = ports.scaffolds().find(run.projectId(), run.id());
    // A project scaffolded without main has nothing to be reapplied onto.
    if (scaffold.isPresent() && ports.main().atScaffold(run.projectId(), run.id()).isEmpty()) {
      return Optional.empty();
    }
    Optional<MainSnapshot> now = read(repository.get(), seen.orElse(null));
    if (now.isEmpty()
        || seen.filter(known -> known.commit().equals(now.get().commit())).isPresent()) {
      return Optional.empty();
    }
    if (scaffold.isEmpty()) {
      ports.main().keep(run, now.get(), false, audit.now());
      return Optional.empty();
    }
    MainSnapshot before = seen.orElseThrow();
    if (before.designChanged(now.get().ids())) {
      return Optional.of(CHANGED);
    }
    reapply(run, scaffold.get(), before, now.get());
    return Optional.empty();
  }

  @Override
  public Start start(Run run) {
    Optional<RepositoryName> repository = repository(run);
    if (repository.isEmpty()) {
      return new Start(null, null);
    }
    Optional<MainSnapshot> seen = ports.main().latest(run.projectId(), run.id());
    Optional<MainSnapshot> found = read(repository.get(), seen.orElse(null));
    if (found.isEmpty()) {
      return new Start(null, null);
    }
    MainSnapshot now = found.get();
    // A design made without seeing main was made for a new product.
    boolean changed = seen.map(known -> known.designChanged(now.ids())).orElseGet(now::isProduct);
    if (changed) {
      return new Start(null, CHANGED);
    }
    ports.main().keep(run, now, true, audit.now());
    return new Start(now.isProduct() ? now : null, null);
  }

  private Optional<RepositoryName> repository(Run run) {
    return ports
        .projects()
        .find(run.projectId())
        .flatMap(project -> repositories.apply(project.name()));
  }

  /** What {@code main} holds; the texts that {@code known} has already are not read again. */
  private Optional<MainSnapshot> read(RepositoryName repository, @Nullable MainSnapshot known) {
    Optional<String> head = ports.git().branchHead(repository, MAIN);
    if (head.isEmpty()) {
      return Optional.empty();
    }
    if (known != null && known.commit().equals(head.get())) {
      return Optional.of(known);
    }
    RemoteTree tree = ports.git().tree(repository, head.get());
    Map<String, MainFile> kept = known == null ? Map.of() : MainFile.byContent(known.files());
    Map<String, String> read =
        ports
            .git()
            .texts(
                repository,
                tree.files().values().stream()
                    .filter(contentId -> !kept.containsKey(contentId))
                    .distinct()
                    .toList());
    List<MainFile> files = new ArrayList<>();
    tree.files()
        .forEach((path, contentId) -> {
          MainFile same = kept.get(contentId);
          String text = same == null ? read.get(contentId) : same.text();
          if (text != null && path.length() <= MAX_PATH) {
            files.add(new MainFile(path, contentId, text));
          }
        });
    return Optional.of(new MainSnapshot(head.get(), files));
  }

  /** Writes what {@code main} changed into the run's code, as a code version of the factory. */
  private void reapply(Run run, Scaffold scaffold, MainSnapshot before, MainSnapshot now) {
    ProjectTree tree = ProjectTree.of(scaffold, ports.code().changes(run.id()));
    Reapplication result = Reapplication.of(before, now, scaffold, tree);
    if (result.changes().isEmpty()) {
      ports.main().keep(run, now, false, audit.now());
      return;
    }
    int current = ports.code().currentVersion(run.id());
    List<String> libraries =
        ports
            .code()
            .find(run.projectId(), current)
            .map(found -> found.libraries())
            .orElse(List.of());
    ProjectTree changed = result.applied(tree);
    AtomicReference<AuditEvent> recorded = new AtomicReference<>();
    ports
        .main()
        .reapply(
            run,
            now,
            new NewCodeVersionCommand(
                ports.code().latestVersion(run.id()),
                digests.tree(changed, libraries),
                libraries,
                changed.rules(),
                result.changes()),
            audit.now(),
            number -> {
              AuditEvent event =
                  audit.event(
                      JobService.ACTOR,
                      run.projectId(),
                      AuditAction.RUN_REAPPLIED,
                      "project/" + run.projectId().value() + "/code/" + number,
                      audit.now());
              recorded.set(event);
              return event;
            });
    audit.published(recorded.get());
    if (!result.conflicts().isEmpty()) {
      ports.metrics().conflicted();
    }
  }
}
