package com.kbi.factory.adapter.out.scaffold;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.ProductMain;
import com.kbi.factory.application.service.ScaffoldStep;
import com.kbi.factory.application.service.ports.ScaffoldPorts;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.SourceFile;
import com.kbi.factory.support.Submissions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Writes the project of the sample design to {@code target/scaffold-sample}, exactly as the factory
 * step produces it; scripts/check-starter.py then builds and tests it (PRD-007 AC-002).
 */
class ScaffoldSampleTest implements SubmissionReader, ScaffoldStore {

  private static final Path SAMPLE = Path.of("target", "scaffold-sample");

  private final AtomicReference<Scaffold> stored = new AtomicReference<>();
  private final Map<String, String> design;

  ScaffoldSampleTest() throws IOException {
    design =
        Map.of(
            "openapi.yaml",
            Files.readString(Path.of("src/test/resources/scaffold/openapi.yaml")),
            "db/migration/V1__create_order.sql",
            Submissions.MIGRATION);
  }

  @Test
  void writesTheProjectOfTheSampleDesign() throws IOException {
    Run run =
        Run.created(
            new RunId(UUID.randomUUID()),
            new ProjectId(UUID.randomUUID()),
            1,
            "developer",
            Instant.EPOCH);

    new ScaffoldStep(
            new ScaffoldPorts(
                new ClasspathStarterLibrary(), new ContractOperationTests(), this, this, () -> {}),
            ProductMain.NONE,
            Clock.systemUTC())
        .scaffold(run);

    for (SourceFile file : Objects.requireNonNull(stored.get()).files()) {
      Path target = SAMPLE.resolve(file.path());
      Files.createDirectories(target.getParent());
      Files.writeString(target, file.text());
    }
    assertThat(SAMPLE.resolve("api/openapi.yaml")).isNotEmptyFile();
  }

  @Override
  public boolean save(ProjectId projectId, RunId runId, Scaffold scaffold, Instant at) {
    boolean first = stored.get() == null;
    if (first) {
      stored.set(scaffold);
    }
    return first;
  }

  @Override
  public Optional<Scaffold> find(ProjectId projectId, RunId runId) {
    return Optional.ofNullable(stored.get());
  }

  @Override
  public boolean exists(RunId runId) {
    return stored.get() != null;
  }

  @Override
  public OptionalInt latestDesign(RunId runId) {
    return OptionalInt.of(1);
  }

  @Override
  public List<String> designFiles(ProjectId projectId, int version) {
    return design.keySet().stream().sorted().toList();
  }

  @Override
  public Optional<String> findDesignFile(ProjectId projectId, int version, String path) {
    return Optional.ofNullable(design.get(path));
  }

  @Override
  public OptionalInt latestSpec(RunId runId) {
    return OptionalInt.empty();
  }

  @Override
  public Optional<DesignRevision> findDesign(ProjectId projectId, int version) {
    return Optional.empty();
  }

  @Override
  public Optional<String> findSpec(ProjectId projectId, int version) {
    return Optional.empty();
  }
}
