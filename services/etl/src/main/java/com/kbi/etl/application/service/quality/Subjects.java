package com.kbi.etl.application.service.quality;

import com.kbi.etl.application.model.result.QualityFinding;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.Source;
import java.util.Locale;
import java.util.Map;

/** Tells which dataset something belongs to, and who answers for it. */
final class Subjects {

  /** Who answers for what belongs to no dataset, or to one that nobody describes. */
  private static final String SERVICE = "etl";

  private final LakeDesign design;
  private final SourceStore sources;

  Subjects(LakeDesign design, SourceStore sources) {
    this.design = design;
    this.sources = sources;
  }

  /** What an alert names. */
  record Subject(String dataset, String owner) {

    QualityFinding finding(Map<String, String> labels, long value) {
      return new QualityFinding(dataset, owner, labels, value);
    }
  }

  Subject dataset(String dataset) {
    return design.datasets().stream()
        .filter(known -> known.name().value().equals(dataset))
        .findFirst()
        .map(known -> new Subject(dataset, known.owner()))
        .orElse(new Subject(dataset, SERVICE));
  }

  /** The dataset of the source that the job reads, or that its options name; else its kind. */
  Subject job(JobDefinition job) {
    return job.name()
        .source()
        .flatMap(sources::find)
        .map(Subjects::source)
        .orElseGet(() ->
            dataset(
                job.options().getOrDefault("dataset", job.kind().name().toLowerCase(Locale.ROOT))));
  }

  static Subject source(Source source) {
    return new Subject(source.definition().dataset().value(), source.definition().owner());
  }
}
