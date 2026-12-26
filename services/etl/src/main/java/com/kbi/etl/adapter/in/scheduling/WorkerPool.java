package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.WorkRunsUseCase;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/** The threads that work on runs; on a shutdown they give their runs back. */
public final class WorkerPool implements SmartLifecycle {

  private static final Logger LOG = LoggerFactory.getLogger(WorkerPool.class);
  private static final Duration SHUTDOWN = Duration.ofSeconds(15);

  private final WorkRunsUseCase workRuns;
  private final int size;
  private final Duration pollInterval;
  private volatile List<Thread> threads = List.of();

  /** Works with this many threads, each asking for work after every interval while idle. */
  public WorkerPool(WorkRunsUseCase workRuns, int size, Duration pollInterval) {
    this.workRuns = workRuns;
    this.size = size;
    this.pollInterval = pollInterval;
  }

  @Override
  public void start() {
    threads =
        IntStream.rangeClosed(1, size)
            .mapToObj(number -> Thread.ofPlatform().name("etl-worker-" + number).start(this::loop))
            .toList();
  }

  private void loop() {
    while (!Thread.currentThread().isInterrupted()) {
      try {
        if (!workRuns.workOnNext()) {
          Thread.sleep(pollInterval);
        }
      } catch (InterruptedException e) {
        LOG.debug("The worker stops", e);
        Thread.currentThread().interrupt();
      } catch (RuntimeException e) {
        LOG.error("A worker failed outside a step", e);
        LockSupport.parkNanos(pollInterval.toNanos());
      }
    }
  }

  @Override
  public void stop() {
    List<Thread> stopping = threads;
    threads = List.of();
    stopping.forEach(Thread::interrupt);
    long deadline = System.nanoTime() + SHUTDOWN.toNanos();
    try {
      for (Thread thread : stopping) {
        if (!thread.join(Duration.ofNanos(Math.max(1, deadline - System.nanoTime())))) {
          LOG.warn("A step did not stop in time; its run is taken over when its lease ends");
        }
      }
    } catch (InterruptedException e) {
      LOG.warn("Interrupted while the workers stop", e);
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public boolean isRunning() {
    return !threads.isEmpty();
  }
}
