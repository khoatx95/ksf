package com.kbi.sandbox.application.service;

import com.kbi.sandbox.application.port.in.RemoveLeftoversUseCase;
import com.kbi.sandbox.application.port.in.TakeWorkUseCase;
import com.kbi.sandbox.application.port.out.Sandbox;
import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Takes builds from the factory while there is room, and reports each verdict until the factory has
 * it. A build is held, and so shown to the factory as alive, until then.
 */
public final class WorkService implements TakeWorkUseCase, RemoveLeftoversUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(WorkService.class);

  private final WorkQueue queue;
  private final Sandbox sandbox;
  private final BuildService builds;
  private final Executor executor;
  private final int slots;
  private final Set<UUID> running = ConcurrentHashMap.newKeySet();
  private final Map<UUID, BuildVerdict> unreported = new ConcurrentHashMap<>();

  /** Runs at most {@code slots} builds at once, on {@code executor}. */
  public WorkService(
      WorkQueue queue, Sandbox sandbox, BuildService builds, Executor executor, int slots) {
    this.queue = queue;
    this.sandbox = sandbox;
    this.builds = builds;
    this.executor = executor;
    this.slots = slots;
  }

  @Override
  public void takeWork() {
    try {
      unreported.forEach(this::report);
      List<UUID> holding = new ArrayList<>(running);
      holding.addAll(unreported.keySet());
      queue.claim(holding, slots - running.size()).ifPresent(this::start);
    } catch (SandboxUnavailableException e) {
      LOG.atWarn().setCause(e).log("the factory is not reachable; trying again");
    }
  }

  @Override
  public void removeLeftovers() {
    sandbox.removeLeftovers();
  }

  private void start(BuildWork work) {
    running.add(work.id());
    executor.execute(() -> run(work));
  }

  private void run(BuildWork work) {
    try {
      BuildVerdict verdict = builds.build(work);
      LOG.atInfo()
          .addKeyValue("build.id", work.id())
          .addKeyValue("build.outcome", verdict.outcome())
          .log("build ended");
      unreported.put(work.id(), verdict);
    } finally {
      // A build that ended without a verdict is dropped: the factory counts it as lost.
      running.remove(work.id());
    }
  }

  private void report(UUID buildId, BuildVerdict verdict) {
    queue.report(buildId, verdict);
    unreported.remove(buildId);
  }
}
