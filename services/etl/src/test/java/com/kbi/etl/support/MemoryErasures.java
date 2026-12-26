package com.kbi.etl.support;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.ErasureRequest;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Requests to erase a person, in memory. */
public final class MemoryErasures implements ErasureStore {

  private final Map<UUID, ErasureTask> tasks = new LinkedHashMap<>();
  private final Map<UUID, Instant> searched = new HashMap<>();

  @Override
  public void insert(ErasureTask task, AuditEvent event) {
    tasks.put(task.request().id(), task);
  }

  @Override
  public Optional<ErasureRequest> find(UUID id) {
    return Optional.ofNullable(tasks.get(id)).map(ErasureTask::request);
  }

  @Override
  public List<ErasureRequest> list(int limit, @Nullable String before) {
    return tasks.values().stream().map(ErasureTask::request).toList();
  }

  @Override
  public String position(ErasureRequest request) {
    return request.id().toString();
  }

  @Override
  public Optional<ErasureTask> take(Instant since, Instant now) {
    Optional<ErasureTask> due =
        tasks.values().stream()
            .filter(task -> task.request().completedAt() == null)
            .filter(task -> {
              Instant last = searched.get(task.request().id());
              return last == null || !last.isAfter(since);
            })
            .findFirst();
    due.ifPresent(task -> searched.put(task.request().id(), now));
    return due.map(task -> new ErasureTask(task.request(), task.person(), now));
  }

  @Override
  public void record(UUID id, List<ErasureRequest.Result> results) {
    change(id, null, results);
  }

  @Override
  public void complete(UUID id, Instant at, AuditEvent event) {
    change(id, at, Objects.requireNonNull(tasks.get(id)).request().results());
  }

  private void change(UUID id, @Nullable Instant completedAt, List<ErasureRequest.Result> results) {
    ErasureTask task = Objects.requireNonNull(tasks.get(id));
    ErasureRequest request = task.request();
    tasks.put(
        id,
        new ErasureTask(
            new ErasureRequest(
                id,
                request.personKind(),
                request.requestedAt(),
                request.requestedBy(),
                completedAt,
                results),
            task.person(),
            task.at()));
  }

  @Override
  public Optional<Instant> oldestOpen() {
    return tasks.values().stream()
        .map(ErasureTask::request)
        .filter(request -> request.completedAt() == null)
        .map(ErasureRequest::requestedAt)
        .findFirst();
  }

  @Override
  public long expire(Instant before, boolean isDeleting) {
    return 0;
  }
}
