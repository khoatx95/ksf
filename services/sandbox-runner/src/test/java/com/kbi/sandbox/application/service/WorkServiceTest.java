package com.kbi.sandbox.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkServiceTest {

  private final FakeSandbox sandbox = new FakeSandbox();
  private final Queue queue = new Queue();
  private final List<Runnable> submitted = new ArrayList<>();
  private final WorkService work =
      new WorkService(
          queue,
          sandbox,
          new BuildService(
              sandbox,
              sandbox,
              sandbox,
              Clock.systemUTC(),
              new BuildService.Limits(Duration.ofMinutes(1), Duration.ofMinutes(1))),
          submitted::add,
          1);

  @Test
  void holdsEachBuildUntilTheFactoryHasItsVerdict() {
    BuildWork build = new BuildWork(UUID.randomUUID(), List.of(), List.of(), null);
    queue.waiting.add(build);

    work.takeWork();
    work.takeWork();
    assertThat(queue.claims).containsExactly("[] 1", "[" + build.id() + "] 0");

    submitted.getFirst().run();
    queue.down = true;
    work.takeWork();
    assertThat(queue.reported).isEmpty();

    queue.down = false;
    work.takeWork();
    work.takeWork();

    assertThat(queue.reported).containsExactly(BuildOutcome.PASSED);
    assertThat(queue.claims).endsWith("[] 1", "[] 1");
  }

  @Test
  void removesLeftoversThroughTheSandbox() {
    work.removeLeftovers();

    assertThat(sandbox.calls).containsExactly("remove leftovers");
  }

  private static final class Queue implements WorkQueue {

    private final java.util.Queue<BuildWork> waiting = new ArrayDeque<>();
    private final List<String> claims = new ArrayList<>();
    private final List<BuildOutcome> reported = new ArrayList<>();
    private boolean down;

    @Override
    public Optional<BuildWork> claim(Collection<UUID> holding, int freeSlots) {
      requireUp();
      claims.add(holding + " " + freeSlots);
      return freeSlots > 0 ? Optional.ofNullable(waiting.poll()) : Optional.empty();
    }

    @Override
    public void report(UUID buildId, BuildVerdict verdict) {
      requireUp();
      reported.add(verdict.outcome());
    }

    private void requireUp() {
      if (down) {
        throw new SandboxUnavailableException("down");
      }
    }
  }
}
