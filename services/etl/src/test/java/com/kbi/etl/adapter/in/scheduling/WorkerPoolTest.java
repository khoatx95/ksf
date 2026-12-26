package com.kbi.etl.adapter.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.etl.application.port.in.WorkRunsUseCase;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** The threads around the worker. */
class WorkerPoolTest {

  private static final class Work implements WorkRunsUseCase {
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public boolean workOnNext() {
      if (calls.incrementAndGet() == 1) {
        throw new IllegalStateException("the database is away");
      }
      return calls.get() < 5;
    }

    @Override
    public void renewLeases() {}
  }

  @Test
  void survivesFailuresAndStops() {
    Work work = new Work();
    WorkerPool pool = new WorkerPool(work, 1, Duration.ofMillis(5));
    pool.start();
    await().atMost(Duration.ofSeconds(5)).until(() -> work.calls.get() > 6);
    assertThat(pool.isRunning()).isTrue();
    pool.stop();
    int calls = work.calls.get();
    assertThat(pool.isRunning()).isFalse();
    await()
        .during(Duration.ofMillis(50))
        .atMost(Duration.ofSeconds(1))
        .until(() -> work.calls.get() == calls);
    pool.stop();
  }
}
