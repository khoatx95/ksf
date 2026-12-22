package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.InputVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.InputVersionKey;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.mapping.StorageMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.InputVersionRepository;
import com.kbi.factory.application.model.command.AppendInputCommand;
import com.kbi.factory.application.model.result.AppendedInput;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Stores input versions in PostgreSQL; a version and its audit event share one transaction. */
public final class InputStoreAdapter implements InputStore {

  private final InputVersionRepository versions;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores versions with their audit events in one transaction. */
  public InputStoreAdapter(
      InputVersionRepository versions,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.versions = versions;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public AppendedInput append(AppendInputCommand input, IntFunction<AuditEvent> audit) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          UUID projectId = input.projectId().value();
          int number = versions.nextNumber(projectId, input.submittedAt(), input.author());
          InputVersionEntity row =
              new InputVersionEntity(
                  new InputVersionKey(projectId, number),
                  input.content().toByteArray(),
                  input.digest().value(),
                  input.submittedAt(),
                  input.author());
          versions.save(row);
          AuditEvent event = audit.apply(number);
          events.save(ProjectMapper.toEntity(event));
          return new AppendedInput(StorageMapper.toVersion(row), event);
        }));
  }

  @Override
  public Optional<InputContent> find(ProjectId projectId, int number) {
    return versions
        .findById(new InputVersionKey(projectId.value(), number))
        .map(row -> new InputContent(StorageMapper.toVersion(row), Content.wrap(row.getContent())));
  }

  @Override
  public List<InputVersion> list(ProjectId projectId, int afterNumber, int limit) {
    return versions
        .findByIdProjectIdAndIdVersionNumberGreaterThanOrderByIdVersionNumber(
            projectId.value(), afterNumber, Limit.of(limit))
        .stream()
        .map(row ->
            StorageMapper.toVersion(
                row.getId(),
                row.getCreatedBy(),
                row.getCreatedAt(),
                row.getSha256(),
                row.getSizeBytes()))
        .toList();
  }
}
