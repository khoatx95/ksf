package com.kbi.factory.support;

import com.kbi.factory.adapter.out.pipeline.StubStepExecutor;
import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * The factory steps of a test: a step of a run does what the test scripted, or what the stub does,
 * and every execution is recorded.
 */
public final class ScriptedSteps implements StepExecutor {

  private final StubStepExecutor stub = new StubStepExecutor();
  private final Map<RunId, Queue<Supplier<StepOutcome>>> scripts = new ConcurrentHashMap<>();
  private final List<RunId> executed = new CopyOnWriteArrayList<>();

  /** The next execution of a step of this run does this. */
  public void next(RunId run, Supplier<StepOutcome> behaviour) {
    scripts.computeIfAbsent(run, id -> new ConcurrentLinkedQueue<>()).add(behaviour);
  }

  /** How often a step of the run was executed. */
  public long executions(RunId run) {
    return executed.stream().filter(run::equals).count();
  }

  @Override
  public StepOutcome execute(Run run, FactoryStep step) {
    executed.add(run.id());
    Queue<Supplier<StepOutcome>> script = scripts.get(run.id());
    Supplier<StepOutcome> scripted = script == null ? null : script.poll();
    return scripted == null ? stub.execute(run, step) : scripted.get();
  }
}
