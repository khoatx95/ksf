package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.DesignFileKey;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import com.kbi.factory.adapter.out.persistence.repository.DesignFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.DesignVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.SpecVersionRepository;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.springframework.data.domain.Limit;

/** Reads specs and designs from PostgreSQL. */
public final class SubmissionReaderAdapter implements SubmissionReader {

  /** More files than any design may have: the query stays bounded. */
  private static final int MAX_FILES = 1000;

  private final SpecVersionRepository specs;
  private final DesignVersionRepository designs;
  private final DesignFileRepository files;

  /** Reads the stored versions. */
  public SubmissionReaderAdapter(
      SpecVersionRepository specs, DesignVersionRepository designs, DesignFileRepository files) {
    this.specs = specs;
    this.designs = designs;
    this.files = files;
  }

  @Override
  public OptionalInt latestSpec(RunId runId) {
    return specs
        .findFirstByRunIdOrderByIdVersionNumberDesc(runId.value())
        .map(row -> OptionalInt.of(row.getId().versionNumber()))
        .orElseGet(OptionalInt::empty);
  }

  @Override
  public OptionalInt latestDesign(RunId runId) {
    return designs
        .findFirstByRunIdOrderByIdVersionNumberDesc(runId.value())
        .map(row -> OptionalInt.of(row.getId().versionNumber()))
        .orElseGet(OptionalInt::empty);
  }

  @Override
  public Optional<DesignRevision> findDesign(ProjectId projectId, int version) {
    return designs
        .findById(new VersionKey(projectId.value(), version))
        .map(row ->
            new DesignRevision(
                version,
                new RunId(row.getRunId()),
                row.getSpecVersionNumber(),
                new ContentDigest(row.getSha256())));
  }

  @Override
  public Optional<String> findSpec(ProjectId projectId, int version) {
    return specs
        .findById(new VersionKey(projectId.value(), version))
        .map(row -> text(row.getSpecBytes()));
  }

  @Override
  public List<String> designFiles(ProjectId projectId, int version) {
    return files.paths(projectId.value(), version, Limit.of(MAX_FILES));
  }

  @Override
  public Optional<String> findDesignFile(ProjectId projectId, int version, String path) {
    return files
        .findById(new DesignFileKey(projectId.value(), version, path))
        .map(row -> text(row.getFileBytes()));
  }

  private static String text(byte[] bytes) {
    return new String(bytes, StandardCharsets.UTF_8);
  }
}
