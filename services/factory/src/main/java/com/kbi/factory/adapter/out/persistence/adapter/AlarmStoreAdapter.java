package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.ClearedAlarmEntity;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.ClearedAlarmRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.application.model.command.ClearedAlarmRecord;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.port.out.AlarmStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.ClearedAlarm;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores cleared alarms in PostgreSQL. The lock on the run's row takes two people who clear alarms
 * of one run one after the other, so the second sees what the first cleared.
 */
public final class AlarmStoreAdapter implements AlarmStore {

  private final ClearedAlarmRepository alarms;
  private final RunRepository runs;
  private final RunStore runStore;
  private final RunStepRepository steps;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores alarms, changing their runs through {@code runStore}. */
  public AlarmStoreAdapter(
      ClearedAlarmRepository alarms,
      RunRepository runs,
      RunStore runStore,
      RunStepRepository steps,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.alarms = alarms;
    this.runs = runs;
    this.runStore = runStore;
    this.steps = steps;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public void clear(ClearedAlarmRecord record) {
    transactions.executeWithoutResult(status -> {
      UUID runId = record.run().id().value();
      if (runs.lockIfUnchanged(runId, record.run().version()) == 0
          || alarms.countByRunId(runId) != record.earlier()) {
        throw new ConcurrentRunChangeException();
      }
      RunChangeCommand change = record.change();
      if (change == null) {
        events.save(ProjectMapper.toEntity(record.event()));
      } else {
        runStore.apply(change);
        // The agent starts over with its attempts when the run comes back to it.
        steps.reset(runId);
      }
      ClearedAlarm alarm = record.alarm();
      alarms.save(
          new ClearedAlarmEntity(
              UUID.randomUUID(),
              runId,
              record.projectId().value(),
              alarm.alarmId(),
              alarm.codeVersion(),
              alarm.summary().substring(0, Math.min(alarm.summary().length(), 700)),
              alarm.reason(),
              alarm.at(),
              alarm.clearedBy()));
    });
  }
}
