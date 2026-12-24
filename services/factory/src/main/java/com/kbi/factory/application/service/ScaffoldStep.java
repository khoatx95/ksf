package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.service.ports.ScaffoldPorts;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScaffoldFile;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Turns an approved design into a project (PRD-007): the latest starter, the approved contract and
 * migrations, and the API tests of that contract. The agent then writes the code.
 */
public final class ScaffoldStep implements ScaffoldWork {

  /** Where a scaffolded project keeps the approved contract. */
  private static final String CONTRACT = "api/openapi.yaml";

  private final ScaffoldPorts ports;
  private final Clock clock;

  /** Wires the step to its ports. */
  public ScaffoldStep(ScaffoldPorts ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public StepOutcome scaffold(Run run) {
    // The step may run again after a crash: the scaffold that was stored first stays.
    if (!ports.store().exists(run.id())
        && ports.store().save(run.projectId(), run.id(), project(run), clock.instant())) {
      ports.metrics().scaffoldCreated();
    }
    return StepOutcome.passed(RunEvent.NEEDS_AGENT);
  }

  private Scaffold project(Run run) {
    Scaffold starter = ports.starters().latest();
    int design =
        ports
            .submissions()
            .latestDesign(run.id())
            .orElseThrow(() -> new IllegalStateException("The approved run has no design"));
    List<ScaffoldFile> files = new ArrayList<>(starter.files());
    for (String path : ports.submissions().designFiles(run.projectId(), design)) {
      String text = designFile(run, design, path);
      if (DesignDocument.CONTRACT_PATH.equals(path)) {
        files.add(new ScaffoldFile(CONTRACT, text));
        files.add(ports.tests().tests(text));
      } else {
        files.add(new ScaffoldFile("src/main/resources/" + path, text));
      }
    }
    files.sort(Comparator.comparing(ScaffoldFile::path));
    return new Scaffold(starter.starter(), files, starter.locked());
  }

  private String designFile(Run run, int design, String path) {
    return ports
        .submissions()
        .findDesignFile(run.projectId(), design, path)
        .orElseThrow(() -> new IllegalStateException("A file of the design is missing"));
  }
}
