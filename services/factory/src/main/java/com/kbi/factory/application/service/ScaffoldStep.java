package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.service.ports.ScaffoldPorts;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.SourceFile;
import java.time.Clock;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * Turns an approved design into a project (PRD-007): the latest starter, the approved contract and
 * migrations, and the API tests of that contract. The agent then writes the code.
 */
public final class ScaffoldStep implements ScaffoldWork {

  private final ScaffoldPorts ports;
  private final ProductMain main;
  private final Clock clock;

  /** Wires the step to its ports. */
  public ScaffoldStep(ScaffoldPorts ports, ProductMain main, Clock clock) {
    this.ports = ports;
    this.main = main;
    this.clock = clock;
  }

  @Override
  public StepOutcome scaffold(Run run) {
    // The step may run again after a crash: the scaffold that was stored first stays.
    if (!ports.store().exists(run.id())) {
      ProductMain.Start start = main.start(run);
      String changed = start.changed();
      if (changed != null) {
        return StepOutcome.mainChanged(changed);
      }
      if (ports
          .store()
          .save(run.projectId(), run.id(), project(run, start.product()), clock.instant())) {
        ports.metrics().scaffoldCreated();
      }
    }
    return StepOutcome.passed(RunEvent.NEEDS_AGENT);
  }

  /**
   * The project: the latest starter, or for an existing product what its {@code main} holds
   * (PRD-014 FR-001), with the approved design and its API tests written over it.
   */
  private Scaffold project(Run run, @Nullable MainSnapshot product) {
    Scaffold starter = ports.starters().latest();
    int design =
        ports
            .submissions()
            .latestDesign(run.id())
            .orElseThrow(() -> new IllegalStateException("The approved run has no design"));
    Map<String, String> files = new TreeMap<>();
    if (product == null) {
      starter.files().forEach(file -> files.put(file.path(), file.text()));
    } else {
      files.putAll(product.texts());
    }
    for (String path : ports.submissions().designFiles(run.projectId(), design)) {
      String text = designFile(run, design, path);
      if (DesignDocument.CONTRACT_PATH.equals(path)) {
        files.put(MainSnapshot.CONTRACT, text);
        SourceFile tests = ports.tests().tests(text);
        files.put(tests.path(), tests.text());
      } else {
        files.put("src/main/resources/" + path, text);
      }
    }
    return new Scaffold(
        starter.starter(),
        files.entrySet().stream()
            .map(file -> new SourceFile(file.getKey(), file.getValue()))
            .toList(),
        starter.locked());
  }

  private String designFile(Run run, int design, String path) {
    return ports
        .submissions()
        .findDesignFile(run.projectId(), design, path)
        .orElseThrow(() -> new IllegalStateException("A file of the design is missing"));
  }
}
