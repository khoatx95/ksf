package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.RenewJobLeasesUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** The worker of the job queue: takes due jobs and keeps the leases of the running ones. */
public class JobScheduler {

  private final RunDueJobsUseCase runJobs;
  private final RenewJobLeasesUseCase renewLeases;

  /** Drives the queue with the use cases. */
  public JobScheduler(RunDueJobsUseCase runJobs, RenewJobLeasesUseCase renewLeases) {
    this.runJobs = runJobs;
    this.renewLeases = renewLeases;
  }

  /** Runs the jobs that are due; a queued job starts within one interval while idle. */
  @Scheduled(fixedDelayString = "${factory.runs.poll-interval}")
  public void runDueJobs() {
    runJobs.runDueJobs();
  }

  /** Runs on a thread of its own while a job runs. */
  @Scheduled(fixedDelayString = "${factory.runs.heartbeat-interval}")
  public void renewLeases() {
    renewLeases.renewLeases();
  }
}
