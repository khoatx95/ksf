package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.ExtractionProgress;
import com.kbi.etl.application.model.result.PartitionProgress;
import com.kbi.etl.domain.model.ExtractionCursor;
import java.util.List;
import java.util.Optional;

/** The documents of an extraction as text. */
public interface ExtractionDocuments {
  /** The checkpoint of a run. */
  String write(ExtractionProgress progress);

  /** What one step did with one partition. */
  String write(PartitionProgress progress);

  /** The manifest of a finished run. */
  String write(ExtractionManifest manifest);

  /** The cursor as the orchestrator keeps it. */
  String write(ExtractionCursor cursor);

  /** Reads a checkpoint back. */
  ExtractionProgress progress(String text);

  /** Reads a partition back. */
  PartitionProgress partition(String text);

  /** Reads a cursor back, also a plain marker that an operator set. */
  ExtractionCursor cursor(String text);

  /** Reads a manifest back. */
  ExtractionManifest manifest(String text);

  /** The value at a JSON pointer as text; empty when there is none, or the document is no JSON. */
  Optional<String> text(String document, String pointer);

  /** One line of a rejected part: the record and the rules it breaks. */
  String rejected(String record, List<String> violations);
}
