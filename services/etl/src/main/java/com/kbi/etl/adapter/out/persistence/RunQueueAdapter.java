package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.ClaimedRun;
import com.kbi.etl.application.port.out.RunQueue;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Hands queued runs to workers under leases that end by themselves. */
public final class RunQueueAdapter implements RunQueue {

  private static final String HELD =
      " where id = :id and run_state = 'RUNNING' and lease_token = :lease";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;

  /** Uses the service's data-only role. */
  public RunQueueAdapter(JdbcClient jdbc, TransactionOperations transactions) {
    this.jdbc = jdbc;
    this.transactions = transactions;
  }

  @Override
  public Optional<ClaimedRun> claim(Set<JobKind> kinds, String worker, Instant now, Instant until) {
    UUID lease = UUID.randomUUID();
    Optional<Run> claimed =
        transactions.execute(status -> {
          Optional<Run> run =
              jdbc.sql(
                      """
                      update job_run set run_state = 'RUNNING', worker_name = :worker,
                        lease_token = :lease, lease_until = :until, step_began_at = :at,
                        started_at = coalesce(started_at, :at), updated_at = :at,
                        updated_by = :worker
                      where id = (
                        select id from job_run
                        where run_state = 'QUEUED' and job_kind in (:kinds)
                        order by created_at, id limit 1 for update skip locked)
                      returning *
                      """)
                  .param("worker", worker)
                  .param("lease", lease)
                  .param("until", Timestamp.from(until))
                  .param("at", Timestamp.from(now))
                  .param("kinds", kinds.stream().map(JobKind::name).toList())
                  .query(RunRows::run)
                  .optional();
          run.ifPresent(taken ->
              RunRows.append(
                  jdbc,
                  taken.id(),
                  new RunTransition(
                      RunState.QUEUED, RunEvent.START, RunState.RUNNING, worker, null, now)));
          return run;
        });
    return claimed.map(run -> new ClaimedRun(run, lease));
  }

  @Override
  public void renew(Set<UUID> leases, Instant begunAfter, Instant until) {
    jdbc.sql(
            "update job_run set lease_until = :until where run_state = 'RUNNING'"
                + " and lease_token in (:leases) and step_began_at > :begunAfter")
        .param("until", Timestamp.from(until))
        .param("leases", leases)
        .param("begunAfter", Timestamp.from(begunAfter))
        .update();
  }

  @Override
  public boolean commit(ClaimedRun claimed, RunProgress progress, Instant now) {
    return store(claimed, progress, now);
  }

  @Override
  public boolean retry(ClaimedRun claimed, RunProgress progress, Instant now) {
    return store(claimed, progress, now);
  }

  private boolean store(ClaimedRun claimed, RunProgress progress, Instant now) {
    return jdbc.sql(
                "update job_run set committed_steps = :steps, step_checkpoint = :checkpoint,"
                    + " failed_attempts = :attempts, failure_reason = :reason,"
                    + " step_began_at = :at, updated_at = :at"
                    + HELD)
            .param("steps", progress.committedSteps())
            .param("checkpoint", progress.checkpoint(), Types.VARCHAR)
            .param("attempts", progress.attempts())
            .param("reason", progress.failure(), Types.VARCHAR)
            .param("at", Timestamp.from(now))
            .param("id", claimed.run().id())
            .param("lease", claimed.lease())
            .update()
        == 1;
  }

  @Override
  public List<Run> abandoned(Instant now, int limit) {
    return jdbc.sql(
            "select * from job_run where run_state = 'RUNNING' and lease_until < :now"
                + " order by lease_until limit :limit")
        .param("now", Timestamp.from(now))
        .param("limit", limit)
        .query(RunRows::run)
        .list();
  }
}
