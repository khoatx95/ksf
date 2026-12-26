package com.kbi.etl.adapter.out.json;

import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.ExtractionProgress;
import com.kbi.etl.application.model.result.PartitionProgress;
import com.kbi.etl.application.port.out.ExtractionDocuments;
import com.kbi.etl.domain.model.ExtractionCursor;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.json.JsonMapper;

/** Writes the documents of an extraction with Jackson. */
public final class JacksonExtractionDocuments implements ExtractionDocuments {

  private final JsonMapper json;

  /** Writes with the mapper of the application. */
  public JacksonExtractionDocuments(JsonMapper json) {
    this.json = json;
  }

  @Override
  public String write(ExtractionProgress progress) {
    return json.writeValueAsString(progress);
  }

  @Override
  public String write(PartitionProgress progress) {
    return json.writeValueAsString(progress);
  }

  @Override
  public String write(ExtractionManifest manifest) {
    return json.writeValueAsString(manifest);
  }

  @Override
  public String write(ExtractionCursor cursor) {
    return json.writeValueAsString(cursor);
  }

  @Override
  public ExtractionProgress progress(String text) {
    return json.readValue(text, ExtractionProgress.class);
  }

  @Override
  public PartitionProgress partition(String text) {
    return json.readValue(text, PartitionProgress.class);
  }

  @Override
  public ExtractionCursor cursor(String text) {
    return text.startsWith("{")
        ? json.readValue(text, ExtractionCursor.class)
        : new ExtractionCursor(text, Set.of());
  }

  @Override
  public ExtractionManifest manifest(String text) {
    return json.readValue(text, ExtractionManifest.class);
  }

  @Override
  public String rejected(String record, List<String> violations) {
    // The record is one JSON document on one line already; parsing it again could change numbers.
    return "{\"violations\":" + json.writeValueAsString(violations) + ",\"record\":" + record + "}";
  }
}
